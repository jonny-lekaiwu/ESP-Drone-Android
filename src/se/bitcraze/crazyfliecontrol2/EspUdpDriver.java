package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.Log;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import se.bitcraze.crazyflie.lib.crtp.CrtpDriver;
import se.bitcraze.crazyflie.lib.crtp.CrtpPacket;
import se.bitcraze.crazyflie.lib.crtp.CrtpPort;
import se.bitcraze.crazyfliecontrol.prefs.PreferencesActivity;

public class EspUdpDriver extends CrtpDriver {
    private static final String TAG = "EspUdpDriver";

    private static final int APP_PORT = 2399;
    private static final int DEVICE_PORT = 2390;
    private static final String DEVICE_ADDRESS = "192.168.26.28";

    public static final int VQ_PROTOCOL_VERSION_UDP_APP = 3;
    public static final int VQ_FLAG_ADAPTIVE_QS = 0x01;
    public static final int VQ_FLAG_WIDESCREEN = 0x02;
    public static final int VQ_FLAG_UDP_APP_CLIENT = 0x04;
    private static final long VQ_KEEPALIVE_INTERVAL_MS = 750L;

    private volatile DatagramSocket mSocket;
    private volatile ReceiveThread mReceiveThread;
    private volatile PostThread mPostThread;
    private final RidStationSender mRidStationSender;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private volatile byte mVideoConfigFlags;

    private final EspActivity mActivity;
    private final Context mAppContext;
    private final BlockingQueue<CrtpPacket> mInQueue;

    private final Runnable mVqKeepaliveRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isConnected()) return;
            enqueueCurrentVideoConfigPacket();
            mMainHandler.postDelayed(this, VQ_KEEPALIVE_INTERVAL_MS);
        }
    };

    public static byte buildUdpAppVqFlags(boolean widescreen, boolean adaptiveQs) {
        int flags = VQ_FLAG_UDP_APP_CLIENT;
        if (adaptiveQs) flags |= VQ_FLAG_ADAPTIVE_QS;
        if (widescreen) flags |= VQ_FLAG_WIDESCREEN;
        return (byte) flags;
    }

    public EspUdpDriver(EspActivity activity) {
        TinyDroneLog.write("UDP", "EspUdpDriver constructor entered");
        mActivity = activity;
        mAppContext = activity.getApplicationContext();
        mInQueue = new LinkedBlockingQueue<>();
        mRidStationSender = new RidStationSender(activity, this);
        refreshVideoFlagsFromPreferences();
        TinyDroneLog.write("UDP", "EspUdpDriver constructor complete");
    }

    private void refreshVideoFlagsFromPreferences() {
        try {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(mActivity);
            boolean wide = prefs.getBoolean(PreferencesActivity.KEY_PREF_UDP_WIDESCREEN, true);
            boolean adaptive = prefs.getBoolean(PreferencesActivity.KEY_PREF_ADAPTIVE_QS, true);
            mVideoConfigFlags = buildUdpAppVqFlags(wide, adaptive);
        } catch (RuntimeException ignored) {
            mVideoConfigFlags = buildUdpAppVqFlags(true, true);
        }
    }

    private void enqueueCurrentVideoConfigPacket() {
        if (!isConnected()) return;
        try {
            CrtpPacket.Header header = new CrtpPacket.Header(2, CrtpPort.PLATFORM);
            byte[] payload = new byte[]{'V', 'Q', (byte) VQ_PROTOCOL_VERSION_UDP_APP, mVideoConfigFlags};
            sendPacket(new CrtpPacket(header.getByte(), payload));
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to enqueue UDP VQ config packet", e);
        }
    }

    public void sendVideoConfigNow(boolean widescreen, boolean adaptiveQs) {
        mVideoConfigFlags = buildUdpAppVqFlags(widescreen, adaptiveQs);
        if (!isConnected()) return;
        enqueueCurrentVideoConfigPacket();
        mMainHandler.postDelayed(this::enqueueCurrentVideoConfigPacket, 25L);
    }

    @Override
    public void connect() throws IOException {
        Log.w(TAG, "Connect()");
        TinyDroneLog.write("UDP", "connect() entered");
        if (mSocket != null) {
            throw new IllegalStateException("Connection already started");
        }

        notifyConnectionRequested();

        if (!WifiLinkBooster.isWifiReadyForDrone(mAppContext)) {
            notifyConnectionFailed("请先开启并连接无人机 Wi-Fi");
            return;
        }

        // Pin SoftAP TRANSPORT_WIFI + acquire WIFI_MODE_FULL_LOW_LATENCY lock.
        // Only trigger connectionLost when the actual Wi-Fi transport disappears,
        // NEVER on Android's spurious getConnectionInfo().getNetworkId() == -1 broadcasts!
        WifiLinkBooster.acquireForSession(mAppContext, new Runnable() {
            @Override
            public void run() {
                if (!isConnected()) return;
                TinyDroneLog.write("UDP", "Drone Wi-Fi transport lost; closing UDP session");
                disconnect();
                notifyConnectionLost("无人机 Wi-Fi 已断开");
            }
        });

        try {
            InetAddress deviceAddress = InetAddress.getByName(DEVICE_ADDRESS);
            DatagramSocket sock = new DatagramSocket(null);
            sock.setReuseAddress(true);
            try {
                sock.setTrafficClass(0x10); // IPTOS_LOWDELAY
            } catch (Throwable ignored) {
            }
            sock.bind(new InetSocketAddress(APP_PORT));
            WifiLinkBooster.registerAndBindDatagramSocket(mAppContext, sock);
            mSocket = sock;
            TinyDroneLog.write("UDP", "Bound local UDP port " + APP_PORT + " to drone Wi-Fi");

            mReceiveThread = new ReceiveThread(sock);
            mReceiveThread.setPacketQueue(mInQueue);
            mReceiveThread.start();

            mPostThread = new PostThread(mAppContext, sock, deviceAddress);
            mPostThread.start();

            // Announce Android App UDP client (480x272 widescreen + adaptive QS) immediately
            // with triple fast startup announcement so packet loss cannot delay 480x272 promotion.
            refreshVideoFlagsFromPreferences();
            enqueueCurrentVideoConfigPacket();
            mMainHandler.postDelayed(this::enqueueCurrentVideoConfigPacket, 35L);
            mMainHandler.postDelayed(this::enqueueCurrentVideoConfigPacket, 140L);
            mMainHandler.removeCallbacks(mVqKeepaliveRunnable);
            mMainHandler.postDelayed(mVqKeepaliveRunnable, VQ_KEEPALIVE_INTERVAL_MS);

            // Post notifyConnected() on Main Looper so Crazyflie.connect() finishes starting
            // IncomingPacketHandler & ResendQueueHandler before setupFinished() fires.
            mMainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (!isConnected()) return;
                    notifyConnected();
                    TinyDroneLog.write("UDP", "UDP control connected; starting RID");
                    try {
                        mRidStationSender.start();
                    } catch (RuntimeException e) {
                        TinyDroneLog.write("RID", "RID start failed", e);
                        Log.e(TAG, "RID station sender unavailable", e);
                        mRidStationSender.stop();
                    }
                }
            });
        } catch (IOException e) {
            TinyDroneLog.write("UDP", "Socket connection failed", e);
            if (mSocket != null) {
                mSocket.close();
                mSocket = null;
            }
            WifiLinkBooster.release(mAppContext);
            notifyConnectionFailed("创建 UDP 控制连接失败");
        }
    }

    @Override
    public void disconnect() {
        mMainHandler.removeCallbacksAndMessages(null);
        mRidStationSender.stop();
        WifiLinkBooster.release(mAppContext);
        DatagramSocket sock = mSocket;
        mSocket = null;
        if (sock != null) {
            sock.close();
            if (mReceiveThread != null) {
                mReceiveThread.interrupt();
                mReceiveThread.setPacketQueue(null);
                mReceiveThread = null;
            }
            if (mPostThread != null) {
                mPostThread.interrupt();
                mPostThread = null;
            }
            notifyDisconnected();
        }
    }

    volatile FlightDiagnostics diagnostics;

    @Override
    public boolean isConnected() {
        DatagramSocket sock = mSocket;
        return sock != null && !sock.isClosed();
    }

    @Override
    public void sendPacket(CrtpPacket packet) {
        PostThread post = mPostThread;
        if (mSocket == null || post == null) {
            return;
        }
        post.sendPacket(packet);
    }

    @Override
    public CrtpPacket receivePacket(int wait) {
        try {
            return mInQueue.poll(wait, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Log.w(TAG, "ReceivePacket Interrupted");
            return null;
        }
    }

    private static class PostThread extends Thread {
        private final BlockingQueue<CrtpPacket> mmQueue = new LinkedBlockingQueue<>();
        private final Context mmContext;
        private final DatagramSocket mmSocket;
        private final InetAddress mmDevAddress;
        private long mmLastErrorLogAtMs = 0L;

        PostThread(Context appContext, DatagramSocket socket, InetAddress devAddress) {
            super("TinyDrone-udp-tx");
            mmContext = appContext;
            mmSocket = socket;
            mmDevAddress = devAddress;
        }

        void sendPacket(CrtpPacket packet) {
            // Cap backlog during brief radio hiccups so stale setpoints never queue behind fresh ones
            if (mmQueue.size() > 24) {
                mmQueue.poll();
            }
            mmQueue.offer(packet);
        }

        @Override
        public void run() {
            while (!mmSocket.isClosed() && !isInterrupted()) {
                try {
                    CrtpPacket packet = mmQueue.take();
                    byte[] data = packet.toByteArray();
                    byte[] buf = new byte[data.length + 1];
                    System.arraycopy(data, 0, buf, 0, data.length);
                    int checksum = 0;
                    for (byte b : data) {
                        checksum += (b & 0xff);
                    }
                    buf[buf.length - 1] = (byte) checksum;
                    DatagramPacket udpPacket =
                            new DatagramPacket(buf, buf.length, mmDevAddress, DEVICE_PORT);
                    mmSocket.send(udpPacket);
                } catch (InterruptedException e) {
                    break;
                } catch (IOException e) {
                    if (mmSocket.isClosed() || isInterrupted()) {
                        break;
                    }
                    // NEVER close mmSocket and kill flight control on a transient ENETUNREACH /
                    // ENOBUFS during Android 4G/5G route handoff: re-bind to Wi-Fi and continue!
                    WifiLinkBooster.bindDatagramSocket(mmContext, mmSocket);
                    long now = SystemClock.elapsedRealtime();
                    if (now - mmLastErrorLogAtMs > 1500L) {
                        mmLastErrorLogAtMs = now;
                        Log.w(TAG, "Transient UDP send IOException (re-bound to Wi-Fi): " + e.getMessage());
                    }
                    try {
                        Thread.sleep(6L);
                    } catch (InterruptedException ie) {
                        break;
                    }
                } catch (RuntimeException e) {
                    TinyDroneLog.write("UDP", "Discarding packet that failed to serialize", e);
                }
            }

            Log.d(TAG, "run: PostThread End");
        }
    }

    private class ReceiveThread extends Thread {
        private final DatagramSocket mmSocket;
        private volatile BlockingQueue<CrtpPacket> mmQueue;

        ReceiveThread(DatagramSocket socket) {
            super("TinyDrone-udp-rx");
            mmSocket = socket;
        }

        void setPacketQueue(BlockingQueue<CrtpPacket> queue) {
            mmQueue = queue;
        }

        @Override
        public void run() {
            byte[] buf = new byte[1024];
            DatagramPacket udpPacket = new DatagramPacket(buf, buf.length);
            while (!mmSocket.isClosed() && !isInterrupted()) {
                try {
                    udpPacket.setLength(buf.length);
                    mmSocket.receive(udpPacket);
                    if (udpPacket.getLength() < 2) continue;
                    byte[] raw = udpPacket.getData();
                    byte[] data = new byte[udpPacket.getLength() - 1];
                    System.arraycopy(udpPacket.getData(), udpPacket.getOffset(), data, 0, data.length);
                    int checksum = 0;
                    for (byte b : data) {
                        checksum += (b & 0xff);
                    }
                    if (raw[udpPacket.getOffset() + udpPacket.getLength() - 1] != (byte) checksum) {
                        Log.w(TAG, "Receive Invalid packet");
                        continue;
                    }
                    FlightDiagnostics recorder = diagnostics;
                    if (recorder != null) recorder.onPacket(data);
                    if (data.length == 11 && (data[0] & 0xff) == 0xf3 && (data[1] & 0xff) == 0x05) {
                        ByteBuffer telemetry = ByteBuffer.wrap(data, 2, 9).order(ByteOrder.LITTLE_ENDIAN);
                        float battery = telemetry.getFloat();
                        short heightMm = telemetry.getShort();
                        int flightMode = telemetry.get() & 0xff;
                        int ridOperationState = telemetry.get() & 0xff;
                        int altitudeHoldState = telemetry.get() & 0xff;
                        float relativeHeight = heightMm == Short.MIN_VALUE ? Float.NaN : heightMm / 1000.0f;
                        if (mActivity instanceof MainActivity) {
                            MainActivity mainActivity = (MainActivity) mActivity;
                            mainActivity.setBatteryLevel(battery);
                            mainActivity.setFlightTelemetry(relativeHeight, flightMode, ridOperationState);
                            boolean assistedMode = flightMode == 0x01 || flightMode == 0x02;
                            mainActivity.configureAltitudeHoldControl(assistedMode);
                            mainActivity.setAltitudeHoldState(assistedMode ? altitudeHoldState : -1);
                            if (flightMode == 0x01 && altitudeHoldState == 0x00) {
                                mainActivity.lockAltitudeHoldAfterLanding();
                            }
                        }
                        continue;
                    }
                    if (data.length >= 6 && data[0] == (byte) 0xff && data[1] == 0x01) {
                        float battery = ByteBuffer.wrap(data, 2, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
                        if (mActivity instanceof MainActivity) {
                            ((MainActivity) mActivity).setBatteryLevel(battery);
                        }
                        continue;
                    }
                    BlockingQueue<CrtpPacket> q = mmQueue;
                    if (q != null) {
                        CrtpPacket packet = new CrtpPacket(data);
                        q.add(packet);
                    }
                } catch (IOException e) {
                    if (mmSocket.isClosed() || isInterrupted()) {
                        break;
                    }
                    Log.w(TAG, "receivePacket: IOException: " + e.getMessage());
                }
            }
            Log.d(TAG, "run: ReceiveThread End");
        }
    }
}
