package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * Shock-free SoftAP Wi-Fi network keeper & low-latency WifiLock manager:
 * 1. warmUp() pre-registers the TRANSPORT_WIFI (without NET_CAPABILITY_INTERNET) NetworkRequest
 *    once at Activity startup so clicking "连接" NEVER triggers an asynchronous netd route bounce
 *    or mid-stream socket reset 400 ms after connecting.
 * 2. Never calls bindProcessToNetwork() or bindSocket() on already-open, actively-transmitting
 *    sockets inside onAvailable(); sockets bind once at creation time (and re-bind only if send()
 *    actually encounters a route IOException).
 * 3. Holds Android 10+ WIFI_MODE_FULL_LOW_LATENCY (4) lock during active flight sessions.
 */
public final class WifiLinkBooster {

    private static final String TAG = "WifiLinkBooster";
    private static final String DRONE_SUBNET_PREFIX = "192.168.26.";
    // WifiManager.WIFI_MODE_FULL_LOW_LATENCY added in API 29 (constant value 4)
    private static final int WIFI_MODE_FULL_LOW_LATENCY_API29 = 4;

    private static final Object sLock = new Object();
    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());

    private static WifiManager.WifiLock sWifiLock;
    private static ConnectivityManager.NetworkCallback sNetworkCallback;
    private static volatile Network sPinnedWifiNetwork;
    private static volatile Runnable sWifiLostListener;
    private static boolean sSessionActive;

    private WifiLinkBooster() {
    }

    /** Pre-pin TRANSPORT_WIFI at Activity startup so connect() experiences zero 400ms netd shock. */
    public static void warmUp(Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        synchronized (sLock) {
            ensureWifiRequestRegisteredLocked(appCtx);
            if (sPinnedWifiNetwork == null) {
                sPinnedWifiNetwork = scanActiveWifiNetwork(appCtx);
            }
        }
    }

    public static void acquireForSession(Context context, Runnable onWifiTrulyLost) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        synchronized (sLock) {
            sSessionActive = true;
            sWifiLostListener = onWifiTrulyLost;
            sMainHandler.removeCallbacksAndMessages(null);
            ensureWifiRequestRegisteredLocked(appCtx);
            if (sPinnedWifiNetwork == null) {
                sPinnedWifiNetwork = scanActiveWifiNetwork(appCtx);
            }
            acquireLowLatencyWifiLockLocked(appCtx);
        }
    }

    /** Releases session WifiLock while keeping the pre-warmed NetworkCallback steady. */
    public static void endSession(Context context) {
        synchronized (sLock) {
            sSessionActive = false;
            sWifiLostListener = null;
            sMainHandler.removeCallbacksAndMessages(null);
            releaseWifiLockLocked();
        }
    }

    /** Full teardown when MainActivity is destroyed. */
    public static void shutdownAll(Context context) {
        final Context appCtx = (context != null) ? context.getApplicationContext() : null;
        synchronized (sLock) {
            sSessionActive = false;
            sWifiLostListener = null;
            sPinnedWifiNetwork = null;
            sMainHandler.removeCallbacksAndMessages(null);
            releaseWifiLockLocked();
            if (appCtx != null) {
                unregisterWifiRequestLocked(appCtx);
            }
        }
    }

    /** Binds a newly created DatagramSocket once before its first send/receive. */
    public static boolean bindNewDatagramSocket(Context context, DatagramSocket socket) {
        return bindDatagramSocketInternal(context, socket, false);
    }

    /** Called ONLY when an active DatagramSocket.send() hits an IOException (e.g. 4G/5G route shift). */
    public static boolean rebindDatagramSocketOnError(Context context, DatagramSocket socket) {
        return bindDatagramSocketInternal(context, socket, true);
    }

    private static boolean bindDatagramSocketInternal(
            Context context, DatagramSocket socket, boolean forceRefresh) {
        if (socket == null || socket.isClosed()) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
            return false;
        }
        Context appCtx = (context != null) ? context.getApplicationContext() : null;
        Network wifi = forceRefresh ? scanActiveWifiNetwork(appCtx) : findActiveWifiNetwork(appCtx);
        if (wifi == null) return false;
        try {
            sPinnedWifiNetwork = wifi;
            wifi.bindSocket(socket);
            return true;
        } catch (Throwable t) {
            Network fresh = scanActiveWifiNetwork(appCtx);
            if (fresh != null && fresh != wifi) {
                try {
                    sPinnedWifiNetwork = fresh;
                    fresh.bindSocket(socket);
                    return true;
                } catch (Throwable ignored) {
                }
            }
            Log.w(TAG, "bindSocket(DatagramSocket) skipped: " + t.getMessage());
            return false;
        }
    }

    public static Network findActiveWifiNetwork(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return null;
        }
        Network pinned = sPinnedWifiNetwork;
        if (pinned != null) {
            try {
                ConnectivityManager cm = (ConnectivityManager)
                        context.getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm == null) return pinned;
                NetworkCapabilities caps = cm.getNetworkCapabilities(pinned);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return pinned;
                }
            } catch (Throwable ignored) {
            }
        }
        Network scanned = scanActiveWifiNetwork(context);
        if (scanned != null) {
            sPinnedWifiNetwork = scanned;
        }
        return scanned;
    }

    private static Network scanActiveWifiNetwork(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return null;
        }
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return null;
            Network[] networks = cm.getAllNetworks();
            if (networks == null) return null;
            for (Network net : networks) {
                if (net == null) continue;
                NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return net;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static boolean hasDroneSubnetInterface() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return false;
            while (ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (nif == null || !nif.isUp() || nif.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address) {
                        String ip = addr.getHostAddress();
                        if (ip != null && ip.startsWith(DRONE_SUBNET_PREFIX)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isWifiReadyForDrone(Context context) {
        if (hasDroneSubnetInterface()) return true;
        if (findActiveWifiNetwork(context) != null) return true;
        if (context != null) {
            try {
                WifiManager wm = (WifiManager) context.getApplicationContext()
                        .getSystemService(Context.WIFI_SERVICE);
                return wm != null && wm.isWifiEnabled();
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    private static void acquireLowLatencyWifiLockLocked(Context appCtx) {
        try {
            if (sWifiLock == null) {
                WifiManager wm = (WifiManager) appCtx.getSystemService(Context.WIFI_SERVICE);
                if (wm == null) return;
                int mode = (Build.VERSION.SDK_INT >= 29)
                        ? WIFI_MODE_FULL_LOW_LATENCY_API29
                        : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                sWifiLock = wm.createWifiLock(mode, "TinyDrone:LowLatencyUdpLock");
                sWifiLock.setReferenceCounted(false);
            }
            if (!sWifiLock.isHeld()) {
                sWifiLock.acquire();
                TinyDroneLog.write("WIFI", "Acquired low-latency WifiLock (sdk=" + Build.VERSION.SDK_INT + ")");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to acquire WifiLock", t);
        }
    }

    private static void releaseWifiLockLocked() {
        try {
            if (sWifiLock != null && sWifiLock.isHeld()) {
                sWifiLock.release();
                TinyDroneLog.write("WIFI", "Released low-latency WifiLock");
            }
        } catch (Throwable ignored) {
        }
    }

    private static void ensureWifiRequestRegisteredLocked(final Context appCtx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
        if (sNetworkCallback != null) return;
        try {
            final ConnectivityManager cm = (ConnectivityManager)
                    appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;

            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();

            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    synchronized (sLock) {
                        // Cache the Wi-Fi Network handle quietly WITHOUT calling bindProcessToNetwork
                        // or re-binding live sockets (which caused 400ms post-connect TCP RST / pause)!
                        sPinnedWifiNetwork = network;
                        sMainHandler.removeCallbacksAndMessages(null);
                    }
                    TinyDroneLog.write("WIFI", "Drone TRANSPORT_WIFI handle cached");
                }

                @Override
                public void onLost(Network network) {
                    synchronized (sLock) {
                        if (sPinnedWifiNetwork != null && sPinnedWifiNetwork.equals(network)) {
                            sPinnedWifiNetwork = null;
                        }
                        Network replacement = scanActiveWifiNetwork(appCtx);
                        if (replacement != null) {
                            sPinnedWifiNetwork = replacement;
                            return;
                        }
                        if (!sSessionActive) return;

                        sMainHandler.removeCallbacksAndMessages(null);
                        sMainHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                Runnable lostCb = null;
                                synchronized (sLock) {
                                    if (!sSessionActive) return;
                                    Network checkNet = scanActiveWifiNetwork(appCtx);
                                    if (checkNet != null) {
                                        sPinnedWifiNetwork = checkNet;
                                        return;
                                    }
                                    if (hasDroneSubnetInterface()) {
                                        return;
                                    }
                                    lostCb = sWifiLostListener;
                                }
                                if (lostCb != null) {
                                    TinyDroneLog.write("WIFI", "Confirmed drone Wi-Fi link lost");
                                    lostCb.run();
                                }
                            }
                        }, 800L);
                    }
                }
            };

            try {
                cm.requestNetwork(req, cb);
            } catch (Throwable restricted) {
                cm.registerNetworkCallback(req, cb);
            }
            sNetworkCallback = cb;
        } catch (Throwable t) {
            Log.w(TAG, "Wi-Fi callback registration skipped: " + t.getMessage());
        }
    }

    private static void unregisterWifiRequestLocked(Context appCtx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
        if (sNetworkCallback == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.unregisterNetworkCallback(sNetworkCallback);
            }
        } catch (Throwable ignored) {
        } finally {
            sNetworkCallback = null;
        }
    }
}
