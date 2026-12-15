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

import java.lang.ref.WeakReference;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.List;

/**
 * Pins TinyDrone's UDP control (2399->2390), UDP video (5000), and WebSocket/HTTP (80) sockets
 * explicitly to the no-Internet drone SoftAP (192.168.26.x) while holding an Android 10+
 * WIFI_MODE_FULL_LOW_LATENCY lock so the Wi-Fi radio does not enter 802.11 power-save sleep
 * or run periodic 1s off-channel roaming scans during flight.
 */
public final class WifiLinkBooster {

    private static final String TAG = "WifiLinkBooster";
    private static final String DRONE_SUBNET_PREFIX = "192.168.26.";
    // WifiManager.WIFI_MODE_FULL_LOW_LATENCY added in API 29 (constant value 4)
    private static final int WIFI_MODE_FULL_LOW_LATENCY_API29 = 4;

    private static final Object sLock = new Object();
    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());
    private static final List<WeakReference<DatagramSocket>> sTrackedUdpSockets = new ArrayList<>();

    private static WifiManager.WifiLock sWifiLock;
    private static ConnectivityManager.NetworkCallback sNetworkCallback;
    private static volatile Network sPinnedWifiNetwork;
    private static volatile Runnable sWifiLostListener;
    private static boolean sSessionActive;

    private WifiLinkBooster() {
    }

    public static void acquireForSession(Context context, Runnable onWifiTrulyLost) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        synchronized (sLock) {
            sSessionActive = true;
            sWifiLostListener = onWifiTrulyLost;
            acquireLowLatencyWifiLockLocked(appCtx);
            registerDroneWifiRequestLocked(appCtx);
            Network currentWifi = findActiveWifiNetwork(appCtx);
            if (currentWifi != null) {
                sPinnedWifiNetwork = currentWifi;
                bindProcessToWifiLocked(appCtx, currentWifi);
                rebindTrackedSocketsLocked(currentWifi);
            }
        }
    }

    public static void release(Context context) {
        final Context appCtx = (context != null) ? context.getApplicationContext() : null;
        synchronized (sLock) {
            sSessionActive = false;
            sWifiLostListener = null;
            sPinnedWifiNetwork = null;
            sMainHandler.removeCallbacksAndMessages(null);
            releaseWifiLockLocked();
            if (appCtx != null) {
                unregisterWifiRequestLocked(appCtx);
                bindProcessToWifiLocked(appCtx, null);
            }
        }
    }

    public static void registerAndBindDatagramSocket(Context context, DatagramSocket socket) {
        if (socket == null || socket.isClosed()) return;
        synchronized (sLock) {
            pruneClosedSocketsLocked();
            boolean exists = false;
            for (WeakReference<DatagramSocket> ref : sTrackedUdpSockets) {
                if (ref.get() == socket) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                sTrackedUdpSockets.add(new WeakReference<>(socket));
            }
        }
        bindDatagramSocket(context, socket);
    }

    public static boolean bindDatagramSocket(Context context, DatagramSocket socket) {
        if (socket == null || socket.isClosed()) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
            return false;
        }
        Network wifi = sPinnedWifiNetwork;
        if (wifi == null && context != null) {
            wifi = findActiveWifiNetwork(context.getApplicationContext());
        }
        if (wifi == null) return false;
        try {
            wifi.bindSocket(socket);
            return true;
        } catch (Throwable t) {
            Network fresh = (context != null)
                    ? findActiveWifiNetwork(context.getApplicationContext()) : null;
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
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return pinned;
            if (pinned != null) {
                NetworkCapabilities pinnedCaps = cm.getNetworkCapabilities(pinned);
                if (pinnedCaps != null && pinnedCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return pinned;
                }
            }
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

    private static void registerDroneWifiRequestLocked(final Context appCtx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
        if (sNetworkCallback != null) return;
        try {
            final ConnectivityManager cm = (ConnectivityManager)
                    appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;

            NetworkRequest.Builder builder = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);

            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    synchronized (sLock) {
                        if (!sSessionActive) return;
                        sPinnedWifiNetwork = network;
                        sMainHandler.removeCallbacksAndMessages(null);
                        bindProcessToWifiLocked(appCtx, network);
                        rebindTrackedSocketsLocked(network);
                    }
                    TinyDroneLog.write("WIFI", "Pinned drone TRANSPORT_WIFI network available");
                }

                @Override
                public void onLost(Network network) {
                    synchronized (sLock) {
                        if (!sSessionActive) return;
                        if (sPinnedWifiNetwork != null && sPinnedWifiNetwork.equals(network)) {
                            sPinnedWifiNetwork = null;
                        }
                        Network replacement = findActiveWifiNetwork(appCtx);
                        if (replacement != null) {
                            sPinnedWifiNetwork = replacement;
                            bindProcessToWifiLocked(appCtx, replacement);
                            rebindTrackedSocketsLocked(replacement);
                            return;
                        }
                        // Confirm after 650 ms grace period that drone SoftAP is truly gone
                        sMainHandler.removeCallbacksAndMessages(null);
                        sMainHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                Runnable lostCb = null;
                                synchronized (sLock) {
                                    if (!sSessionActive) return;
                                    Network checkNet = findActiveWifiNetwork(appCtx);
                                    if (checkNet != null) {
                                        sPinnedWifiNetwork = checkNet;
                                        bindProcessToWifiLocked(appCtx, checkNet);
                                        rebindTrackedSocketsLocked(checkNet);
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
                        }, 650L);
                    }
                }
            };

            cm.requestNetwork(builder.build(), cb);
            sNetworkCallback = cb;
        } catch (Throwable t) {
            // Fallback to registerNetworkCallback if CHANGE_NETWORK_STATE restricted by OEM policy
            try {
                ConnectivityManager cm = (ConnectivityManager)
                        appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null && sNetworkCallback == null) {
                    NetworkRequest req = new NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            .build();
                    ConnectivityManager.NetworkCallback fallbackCb = new ConnectivityManager.NetworkCallback() {
                        @Override
                        public void onAvailable(Network network) {
                            synchronized (sLock) {
                                if (!sSessionActive) return;
                                sPinnedWifiNetwork = network;
                                bindProcessToWifiLocked(appCtx, network);
                                rebindTrackedSocketsLocked(network);
                            }
                        }
                    };
                    cm.registerNetworkCallback(req, fallbackCb);
                    sNetworkCallback = fallbackCb;
                }
            } catch (Throwable ignored) {
            }
            Log.w(TAG, "requestNetwork fallback: " + t.getMessage());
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

    @SuppressWarnings("deprecation")
    private static void bindProcessToWifiLocked(Context appCtx, Network wifiNetwork) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                cm.bindProcessToNetwork(wifiNetwork);
            } else {
                ConnectivityManager.setProcessDefaultNetwork(wifiNetwork);
            }
        } catch (Throwable t) {
            Log.w(TAG, "bindProcessToNetwork skipped: " + t.getMessage());
        }
    }

    private static void rebindTrackedSocketsLocked(Network wifiNetwork) {
        if (wifiNetwork == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
            return;
        }
        Iterator<WeakReference<DatagramSocket>> it = sTrackedUdpSockets.iterator();
        while (it.hasNext()) {
            DatagramSocket sock = it.next().get();
            if (sock == null || sock.isClosed()) {
                it.remove();
                continue;
            }
            try {
                wifiNetwork.bindSocket(sock);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void pruneClosedSocketsLocked() {
        Iterator<WeakReference<DatagramSocket>> it = sTrackedUdpSockets.iterator();
        while (it.hasNext()) {
            DatagramSocket sock = it.next().get();
            if (sock == null || sock.isClosed()) {
                it.remove();
            }
        }
    }
}
