package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.util.Base64;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wi-Fi-bound RFC-6455 WebSocket (/ws/control) and HTTP (/api/features, /api/telemetry, /api/control)
 * client for Tiny-Drone assisted modes and video/settings synchronization.
 */
public final class DroneWebClient {

    private static final String TAG = "DroneWebClient";
    public static final String DEFAULT_HOST = "192.168.26.28";
    public static final int DEFAULT_PORT = 80;

    public interface Listener {
        void onTelemetry(PosHoldTelemetry telemetry);
        void onFeatures(PosHoldTelemetry.FeaturesInfo features);
        void onWsStateChanged(boolean connected);
    }

    private final Context mContext;
    private final String mHost;
    private final int mPort;
    private final Listener mListener;
    private final SecureRandom mRandom = new SecureRandom();

    private volatile boolean mDesiredConnected;
    private volatile boolean mWsOpen;
    private volatile boolean mFastLoggingPoll;
    private volatile boolean mUdpLinkActive;
    private volatile int mKnownFlightMode;
    private volatile boolean mDesiredWidescreen = true;
    private volatile boolean mDesiredAdaptiveQs = true;
    private volatile boolean mDesiredPdcaLearning = false;
    private volatile Socket mWsSocket;
    private volatile OutputStream mWsOut;
    private final Object mWsWriteLock = new Object();
    private volatile Thread mWorkerThread;
    private volatile long mLastWsTelemetryAtMs;
    private volatile long mLastWsErrorLogAtMs;
    private final AtomicBoolean mOneShotTelemInFlight = new AtomicBoolean(false);

    public DroneWebClient(Context context, Listener listener) {
        this(context, DEFAULT_HOST, DEFAULT_PORT, listener);
    }

    public DroneWebClient(Context context, String host, int port, Listener listener) {
        this.mContext = context != null ? context.getApplicationContext() : null;
        this.mHost = (host == null || host.isEmpty()) ? DEFAULT_HOST : host;
        this.mPort = port > 0 ? port : DEFAULT_PORT;
        this.mListener = listener;
    }

    public void setKnownFlightMode(int flightMode) {
        this.mKnownFlightMode = flightMode;
    }

    public void setFastLoggingPoll(boolean fast) {
        this.mFastLoggingPoll = fast;
    }

    public void setUdpLinkActive(boolean active) {
        this.mUdpLinkActive = active;
    }

    public void setDesiredVideoConfig(boolean widescreen, boolean adaptiveQs) {
        this.mDesiredWidescreen = widescreen;
        this.mDesiredAdaptiveQs = adaptiveQs;
    }

    public void setDesiredPdcaLearning(boolean enabled) {
        this.mDesiredPdcaLearning = enabled;
    }

    private static byte[] buildPdcaPayload(boolean enabled) {
        byte cmd = (byte) (enabled
                ? PosHoldTelemetry.CMD_PDCA_LEARN_ON
                : PosHoldTelemetry.CMD_PDCA_LEARN_OFF);
        return new byte[]{0x50, 0x48, 0x01, cmd};
    }

    public boolean isWsOpen() {
        return mWsOpen;
    }

    public synchronized void start() {
        if (mDesiredConnected && mWorkerThread != null && mWorkerThread.isAlive()) {
            return;
        }
        mDesiredConnected = true;
        Thread worker = new Thread(this::runLoop, "TinyDrone-ws-control");
        worker.setDaemon(true);
        mWorkerThread = worker;
        worker.start();
    }

    public synchronized void stop() {
        mDesiredConnected = false;
        final Socket closingSocket = mWsSocket;
        final boolean wasOpen = mWsOpen;
        mWsOpen = false;
        Thread worker = mWorkerThread;
        mWorkerThread = null;
        if (worker != null) {
            worker.interrupt();
        }
        if (wasOpen && closingSocket != null && !closingSocket.isClosed()) {
            Thread closer = new Thread(() -> {
                sendWsCloseFrameBestEffort();
                closeWsSocketQuietly();
            }, "TinyDrone-ws-close");
            closer.setDaemon(true);
            closer.start();
        } else {
            closeWsSocketQuietly();
        }
    }

    public void probeFeaturesAsync() {
        Thread t = new Thread(() -> {
            PosHoldTelemetry.FeaturesInfo info = fetchFeaturesBlocking(800);
            if (info != null && mListener != null) {
                mListener.onFeatures(info);
            }
        }, "TinyDrone-features-probe");
        t.setDaemon(true);
        t.start();
    }

    private volatile long mManualCheckPollUntilMs = 0L;

    public void sendPosHoldCommandAsync(final int cmdByte, final Runnable onFailure) {
        if (cmdByte == PosHoldTelemetry.CMD_ARM_IDLE
                || cmdByte == PosHoldTelemetry.CMD_ESTOP
                || cmdByte == PosHoldTelemetry.CMD_CLEAR_ESTOP) {
            mManualCheckPollUntilMs = System.currentTimeMillis() + 7500L;
        }
        Thread t = new Thread(() -> {
            boolean ok = sendPosHoldCommandBlocking(cmdByte);
            if (!ok && onFailure != null) {
                onFailure.run();
            }
        }, "TinyDrone-ph-cmd");
        t.setDaemon(true);
        t.start();
    }

    public boolean sendPosHoldCommandBlocking(int cmdByte) {
        if (cmdByte == PosHoldTelemetry.CMD_ARM_IDLE
                || cmdByte == PosHoldTelemetry.CMD_ESTOP
                || cmdByte == PosHoldTelemetry.CMD_CLEAR_ESTOP) {
            mManualCheckPollUntilMs = System.currentTimeMillis() + 7500L;
        }
        byte[] payload = new byte[]{0x50, 0x48, 0x01, (byte) (cmdByte & 0xff)};
        if (mWsOpen && sendWsBinaryFrame(payload)) {
            return true;
        }
        return postControlHttpBlocking(payload, 900);
    }

    public static byte[] buildVqV3Payload(boolean widescreen, boolean adaptiveQs) {
        byte flags = EspUdpDriver.buildUdpAppVqFlags(widescreen, adaptiveQs);
        return new byte[]{'V', 'Q', (byte) EspUdpDriver.VQ_PROTOCOL_VERSION_UDP_APP, flags};
    }

    public void sendVideoConfigAsync(final boolean widescreen, final boolean adaptiveQs) {
        mDesiredWidescreen = widescreen;
        mDesiredAdaptiveQs = adaptiveQs;
        if (mUdpLinkActive && !mWsOpen) {
            // EspUdpDriver already delivers VQ v3 directly over UDP 2390, and runLoop()
            // sends VQ v3 as soon as /ws/control opens; avoid churning short HTTP sockets.
            return;
        }
        Thread t = new Thread(() -> sendVideoConfigBlocking(widescreen, adaptiveQs), "TinyDrone-vq-cmd");
        t.setDaemon(true);
        t.start();
    }

    public boolean sendVideoConfigBlocking(boolean widescreen, boolean adaptiveQs) {
        byte[] payload = buildVqV3Payload(widescreen, adaptiveQs);
        if (mWsOpen && sendWsBinaryFrame(payload)) {
            return true;
        }
        if (mUdpLinkActive) {
            return true;
        }
        return postControlHttpBlocking(payload, 750);
    }

    public static PosHoldTelemetry.FeaturesInfo fetchDefaultFeaturesBlocking(Context context, int timeoutMs) {
        DroneWebClient tmp = new DroneWebClient(context, DEFAULT_HOST, DEFAULT_PORT, null);
        return tmp.fetchFeaturesBlocking(timeoutMs);
    }

    public static boolean sendDefaultCommandBlocking(Context context, int cmdByte) {
        DroneWebClient tmp = new DroneWebClient(context, DEFAULT_HOST, DEFAULT_PORT, null);
        byte[] payload = new byte[]{0x50, 0x48, 0x01, (byte) (cmdByte & 0xff)};
        return tmp.postControlHttpBlocking(payload, 900);
    }

    public static boolean sendDefaultVideoConfigBlocking(Context context, boolean widescreen, boolean adaptiveQs) {
        DroneWebClient tmp = new DroneWebClient(context, DEFAULT_HOST, DEFAULT_PORT, null);
        byte[] payload = buildVqV3Payload(widescreen, adaptiveQs);
        return tmp.postControlHttpBlocking(payload, 750);
    }

    public PosHoldTelemetry.FeaturesInfo fetchFeaturesBlocking(int timeoutMs) {
        String body = httpGetText("/api/features", timeoutMs);
        return PosHoldTelemetry.FeaturesInfo.parseJson(body);
    }

    public PosHoldTelemetry fetchTelemetryHttpBlocking(int timeoutMs) {
        String body = httpGetText("/api/telemetry", timeoutMs);
        return PosHoldTelemetry.parseTelemetryJson(body);
    }

    public void fetchTelemetryOnceAsync() {
        if (!mDesiredConnected || !mOneShotTelemInFlight.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            try {
                PosHoldTelemetry telem = fetchTelemetryHttpBlocking(600);
                if (telem != null && mDesiredConnected && mListener != null) {
                    mListener.onTelemetry(telem);
                }
            } finally {
                mOneShotTelemInFlight.set(false);
            }
        }, "TinyDrone-mc-fetch");
        t.setDaemon(true);
        t.start();
    }

    public String getFirmwareUpdateUrl() {
        return "http://" + mHost + (mPort == 80 ? "" : (":" + mPort)) + "/update";
    }

    private Network findActiveWifiNetwork() {
        return WifiLinkBooster.findActiveWifiNetwork(mContext);
    }

    private Socket createWifiSocket() throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Network wifi = findActiveWifiNetwork();
            if (wifi != null && !("127.0.0.1".equals(mHost) || "localhost".equalsIgnoreCase(mHost))) {
                try {
                    return wifi.getSocketFactory().createSocket();
                } catch (Throwable ignored) {
                }
            }
        }
        return new Socket();
    }

    private HttpURLConnection openHttpConnection(String path, int timeoutMs) throws IOException {
        URL url = new URL("http", mHost, mPort, path);
        HttpURLConnection conn = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Network wifi = findActiveWifiNetwork();
            if (wifi != null && !("127.0.0.1".equals(mHost) || "localhost".equalsIgnoreCase(mHost))) {
                try {
                    conn = (HttpURLConnection) wifi.openConnection(url);
                } catch (Throwable ignored) {
                    conn = null;
                }
            }
        }
        if (conn == null) {
            conn = (HttpURLConnection) url.openConnection();
        }
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setUseCaches(false);
        conn.setRequestProperty("Connection", "close");
        return conn;
    }

    private String httpGetText(String path, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            conn = openHttpConnection(path, timeoutMs);
            conn.setRequestMethod("GET");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), "UTF-8");
            }
        } catch (IOException e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean postControlHttpBlocking(byte[] payload, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            conn = openHttpConnection("/api/control", timeoutMs);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(payload.length);
            conn.setRequestProperty("Content-Type", "application/octet-stream");
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
                out.flush();
            }
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (IOException e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void runLoop() {
        final byte[] phPing = new byte[]{0x50, 0x48, 0x01, 0x00};
        while (mDesiredConnected && !Thread.currentThread().isInterrupted()) {
            PosHoldTelemetry.FeaturesInfo features = fetchFeaturesBlocking(700);
            if (features != null) {
                if (features.flightMode > 0) {
                    mKnownFlightMode = features.flightMode;
                }
                if (mListener != null) {
                    mListener.onFeatures(features);
                }
            }

            Socket socket = null;
            Thread pinger = null;
            try {
                socket = createWifiSocket();
                socket.setTcpNoDelay(true);
                socket.setSoTimeout(1200);
                socket.connect(new InetSocketAddress(mHost, mPort), 900);
                mWsSocket = socket;

                InputStream rawIn = new BufferedInputStream(socket.getInputStream(), 2048);
                OutputStream rawOut = new BufferedOutputStream(socket.getOutputStream(), 512);
                performWebSocketHandshake(rawIn, rawOut);

                synchronized (mWsWriteLock) {
                    mWsOut = rawOut;
                }
                mWsOpen = true;
                TinyDroneLog.write("WS_CTRL", "Connected /ws/control");
                if (mListener != null) mListener.onWsStateChanged(true);

                // Sync VQ v3 video config, PDCA learning state (matching web_remote.html), & initial PH ping
                sendWsBinaryFrame(buildVqV3Payload(mDesiredWidescreen, mDesiredAdaptiveQs));
                boolean pdcaSyncedOnSession = false;
                if (mKnownFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    sendWsBinaryFrame(buildPdcaPayload(mDesiredPdcaLearning));
                    pdcaSyncedOnSession = true;
                }
                sendWsBinaryFrame(phPing);
                final long connectedAt = System.currentTimeMillis();
                pinger = new Thread(() -> {
                    while (mDesiredConnected && mWsOpen && !Thread.currentThread().isInterrupted()) {
                        long now = System.currentTimeMillis();
                        boolean bootProbe = (mKnownFlightMode == 0) && (now - connectedAt < 3500L);
                        boolean manualCheckActive = (now < mManualCheckPollUntilMs);
                        boolean assisted = PosHoldTelemetry.isAssistedMode(mKnownFlightMode);
                        if (assisted || bootProbe || manualCheckActive) {
                            sendWsBinaryFrame(phPing);
                        } else if (mWsOpen) {
                            sendWsBinaryFrame(phPing);
                        } else if (!mUdpLinkActive && now - mLastWsTelemetryAtMs > 1500L) {
                            PosHoldTelemetry httpTelem = fetchTelemetryHttpBlocking(600);
                            if (httpTelem != null && mListener != null) {
                                mListener.onTelemetry(httpTelem);
                            }
                        }
                        // Eliminate ESP32-S3 Core-0 httpd preemption & 2.4 GHz TCP contention
                        // during UDP video streaming: step up to 65 ms ONLY during active takeoff->landing
                        // CSV auto-logging; idle ground / normal flight uses gentle 200..250 ms or 1000 ms.
                        long sleepMs;
                        if (mFastLoggingPoll && assisted) {
                            sleepMs = 65L;
                        } else if (manualCheckActive) {
                            sleepMs = 200L;
                        } else if (assisted || bootProbe) {
                            sleepMs = 250L;
                        } else {
                            sleepMs = 1000L;
                        }
                        try {
                            Thread.sleep(sleepMs);
                        } catch (InterruptedException e) {
                            break;
                        }
                    }
                }, "TinyDrone-ws-ping");
                pinger.setDaemon(true);
                pinger.start();

                socket.setSoTimeout(2500);
                int prevWsIdleMs = 0;
                while (mDesiredConnected && !socket.isClosed()) {
                    try {
                        WsFrame frame = readWsFrame(rawIn);
                        if (frame == null || frame.opcode == 0x8) {
                            break;
                        }
                        if (frame.opcode == 0x9) {
                            sendWsControlFrame(0xA, frame.payload);
                        } else if (frame.opcode == 0x2 && frame.payload != null) {
                            PosHoldTelemetry telem = PosHoldTelemetry.parseWsBinary(
                                    frame.payload, frame.payload.length);
                            if (telem != null) {
                                mLastWsTelemetryAtMs = System.currentTimeMillis();
                                mKnownFlightMode = telem.flightMode;
                                if (!pdcaSyncedOnSession
                                        && telem.flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                                    sendWsBinaryFrame(buildPdcaPayload(mDesiredPdcaLearning));
                                    pdcaSyncedOnSession = true;
                                }
                                int curIdleMs = (telem.posholdPhase == PosHoldTelemetry.PHASE_GROUND)
                                        ? telem.armedIdleMs : 0;
                                if (curIdleMs > 0) {
                                    mManualCheckPollUntilMs = Math.max(mManualCheckPollUntilMs,
                                            mLastWsTelemetryAtMs + curIdleMs + 800L);
                                }
                                if (telem.posholdPhase == PosHoldTelemetry.PHASE_GROUND
                                        && ((prevWsIdleMs > 4900 && curIdleMs > 0 && curIdleMs <= 4900)
                                        || (prevWsIdleMs > 0 && curIdleMs == 0))) {
                                    fetchTelemetryOnceAsync();
                                }
                                prevWsIdleMs = curIdleMs;
                                if (mListener != null) {
                                    mListener.onTelemetry(telem);
                                }
                            }
                        }
                    } catch (SocketTimeoutException timeout) {
                        if (!sendWsBinaryFrame(phPing)) {
                            break;
                        }
                    }
                }
            } catch (IOException e) {
                if (mDesiredConnected) {
                    long nowErr = System.currentTimeMillis();
                    if (nowErr - mLastWsErrorLogAtMs > 3000L) {
                        mLastWsErrorLogAtMs = nowErr;
                        TinyDroneLog.write("WS_ERR", "/ws/control IOException: " + e.getMessage());
                    }
                }
                if (mDesiredConnected && !mUdpLinkActive) {
                    PosHoldTelemetry fallback = fetchTelemetryHttpBlocking(600);
                    if (fallback != null && mListener != null) {
                        mKnownFlightMode = fallback.flightMode;
                        mListener.onTelemetry(fallback);
                    }
                }
            } finally {
                boolean wasOpen = mWsOpen;
                mWsOpen = false;
                synchronized (mWsWriteLock) {
                    mWsOut = null;
                }
                if (pinger != null) pinger.interrupt();
                closeWsSocketQuietly();
                if (wasOpen && mListener != null) {
                    mListener.onWsStateChanged(false);
                }
            }

            if (mDesiredConnected) {
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }

    private void performWebSocketHandshake(InputStream in, OutputStream out) throws IOException {
        byte[] nonce = new byte[16];
        mRandom.nextBytes(nonce);
        String secKey;
        try {
            secKey = Base64.encodeToString(nonce, Base64.NO_WRAP);
        } catch (Throwable jvmFallback) {
            secKey = java.util.Base64.getEncoder().encodeToString(nonce);
        }
        String hostHdr = (mPort == 80) ? mHost : (mHost + ":" + mPort);
        String req = "GET /ws/control HTTP/1.1\r\n"
                + "Host: " + hostHdr + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + secKey + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n\r\n";
        out.write(req.getBytes("UTF-8"));
        out.flush();

        String statusLine = readHttpLine(in);
        if (statusLine == null || !statusLine.contains("101")) {
            throw new IOException("WebSocket handshake rejected: " + statusLine);
        }
        String line;
        while ((line = readHttpLine(in)) != null && !line.isEmpty()) {
            // Drain HTTP response headers
        }
    }

    private static String readHttpLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int prev = -1;
        int cur;
        while ((cur = in.read()) != -1) {
            if (prev == '\r' && cur == '\n') {
                byte[] bytes = buf.toByteArray();
                int len = bytes.length > 0 ? bytes.length - 1 : 0;
                return new String(bytes, 0, len, "UTF-8");
            }
            buf.write(cur);
            if (buf.size() > 4096) throw new IOException("HTTP header line too long");
            prev = cur;
        }
        return buf.size() == 0 ? null : new String(buf.toByteArray(), "UTF-8");
    }

    private boolean sendWsBinaryFrame(byte[] payload) {
        return sendWsControlFrame(0x2, payload);
    }

    private boolean sendWsControlFrame(int opcode, byte[] payload) {
        byte[] body = (payload != null) ? payload : new byte[0];
        if (body.length > 65535) return false;
        byte[] mask = new byte[4];
        mRandom.nextBytes(mask);

        synchronized (mWsWriteLock) {
            OutputStream out = mWsOut;
            if (out == null) return false;
            try {
                out.write(0x80 | (opcode & 0x0f));
                if (body.length <= 125) {
                    out.write(0x80 | body.length);
                } else {
                    out.write(0x80 | 126);
                    out.write((body.length >> 8) & 0xff);
                    out.write(body.length & 0xff);
                }
                out.write(mask);
                for (int i = 0; i < body.length; i++) {
                    out.write(body[i] ^ mask[i & 3]);
                }
                out.flush();
                return true;
            } catch (IOException e) {
                Log.d(TAG, "WS write failed: " + e.getMessage());
                closeWsSocketQuietly();
                return false;
            }
        }
    }

    private static final class WsFrame {
        final int opcode;
        final byte[] payload;
        WsFrame(int opcode, byte[] payload) {
            this.opcode = opcode;
            this.payload = payload;
        }
    }

    private static WsFrame readWsFrame(InputStream in) throws IOException {
        int b0 = in.read();
        if (b0 == -1) return null;
        int b1 = in.read();
        if (b1 == -1) throw new EOFException();

        int opcode = b0 & 0x0f;
        boolean masked = (b1 & 0x80) != 0;
        long len = b1 & 0x7f;
        if (len == 126) {
            int hi = in.read();
            int lo = in.read();
            if ((hi | lo) < 0) throw new EOFException();
            len = ((hi & 0xff) << 8) | (lo & 0xff);
        } else if (len == 127) {
            long full = 0;
            for (int i = 0; i < 8; i++) {
                int v = in.read();
                if (v < 0) throw new EOFException();
                full = (full << 8) | (v & 0xffL);
            }
            len = full;
        }
        if (len < 0 || len > 256 * 1024) {
            throw new IOException("Oversized WS frame: " + len);
        }
        byte[] mask = null;
        if (masked) {
            mask = new byte[4];
            readFully(in, mask, 4);
        }
        byte[] payload = new byte[(int) len];
        readFully(in, payload, (int) len);
        if (masked) {
            for (int i = 0; i < payload.length; i++) {
                payload[i] ^= mask[i & 3];
            }
        }
        return new WsFrame(opcode, payload);
    }

    private static void readFully(InputStream in, byte[] dst, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(dst, off, len - off);
            if (n < 0) throw new EOFException();
            off += n;
        }
    }

    private void sendWsCloseFrameBestEffort() {
        byte[] mask = new byte[4];
        mRandom.nextBytes(mask);
        synchronized (mWsWriteLock) {
            OutputStream out = mWsOut;
            mWsOut = null;
            if (out == null) return;
            try {
                out.write(0x88); // FIN | Close (opcode 0x8)
                out.write(0x80); // MASK | payload len 0
                out.write(mask);
                out.flush();
            } catch (IOException ignored) {
            }
        }
    }

    private void closeWsSocketQuietly() {
        Socket s = mWsSocket;
        mWsSocket = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }
}
