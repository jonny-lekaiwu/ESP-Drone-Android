/* Copyright (C) 2026 TinyDrone contributors
 * Licensed under the GNU General Public License, version 2 or later. */
package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.util.Log;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** Receives the packetized JPEG stream (320x240 or 480x272) produced by Tiny-Drone wifi_esp32.c. */
public final class UdpVideoReceiver extends Thread {
    public interface Listener {
        void onVideoFrame(Bitmap frame);
        void onVideoStatus(String status);
    }

    private static final String TAG = "UdpVideoReceiver";
    private static final int VIDEO_PORT = 5000;
    private static final int PACKET_SIZE = 1400;
    private static final int HEADER_SIZE = 14;
    private static final int PAYLOAD_SIZE = PACKET_SIZE - HEADER_SIZE;
    // Tiny-Drone JPEGs are 3.5-14 KB (capped at 65 KB in firmware); 64 KB buffers stay L2-cache-hot.
    private static final int MAX_FRAME_SIZE = 65536;
    private static final int MAX_PACKETS = (MAX_FRAME_SIZE + PAYLOAD_SIZE - 1) / PAYLOAD_SIZE;
    private static final int RECEIVE_BUFFER_SIZE = 1024 * 1024;

    private static final class FrameBuffer {
        final byte[] data = new byte[MAX_FRAME_SIZE];
        int length;
    }

    private final Context mAppContext;
    private final Listener mListener;
    private static final int FRAME_BUFFER_COUNT = 6;

    private final BlockingQueue<FrameBuffer> mFreeFrames =
            new ArrayBlockingQueue<>(FRAME_BUFFER_COUNT);
    private final BlockingQueue<FrameBuffer> mDecodeFrames = new ArrayBlockingQueue<>(1);
    private final AtomicInteger mReceivedFrameCounter = new AtomicInteger(0);
    private volatile DatagramSocket mSocket;
    private volatile Thread mDecoderThread;
    private volatile boolean mVideoExpected;
    private volatile long mVideoExpectedSince;

    public UdpVideoReceiver(Context context, Listener listener) {
        super("TinyDrone-video-rx");
        mAppContext = (context != null) ? context.getApplicationContext() : null;
        mListener = listener;
        for (int i = 0; i < FRAME_BUFFER_COUNT; i++) {
            mFreeFrames.add(new FrameBuffer());
        }
    }

    public void shutdown() {
        interrupt();
        Thread decoder = mDecoderThread;
        if (decoder != null) decoder.interrupt();
        DatagramSocket socket = mSocket;
        if (socket != null) socket.close();
    }

    public void setVideoExpected(boolean expected) {
        mVideoExpected = expected;
        mVideoExpectedSince = expected ? System.currentTimeMillis() : 0;
        if (!expected) {
            mReceivedFrameCounter.set(0);
        }
    }

    public int getAndResetReceivedFrameCount() {
        return mReceivedFrameCounter.getAndSet(0);
    }

    @Override
    public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY);
        startDecoder();
        byte[] datagram = new byte[PACKET_SIZE];
        boolean[] received = new boolean[MAX_PACKETS];
        FrameBuffer activeFrame = null;
        long currentFrameId = -1;
        int frameSize = 0, expectedPackets = 0, receivedPackets = 0;
        long lastCompleteFrameAt = System.currentTimeMillis();
        long lastProblemReportAt = 0;

        try {
            DatagramSocket socket = bindVideoSocket();
            if (socket == null) return;
            socket.setSoTimeout(1000);
            DatagramPacket packet = new DatagramPacket(datagram, datagram.length);

            while (!isInterrupted() && !socket.isClosed()) {
                packet.setLength(datagram.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException timeout) {
                    if (mVideoExpected && mReceivedFrameCounter.get() == 0) {
                        WifiLinkBooster.rebindDatagramSocketOnError(mAppContext, socket);
                    }
                    long now = System.currentTimeMillis();
                    if (mVideoExpected && now - mVideoExpectedSince > 3000 &&
                            now - lastCompleteFrameAt > 3000 && now - lastProblemReportAt > 1000) {
                        lastProblemReportAt = now;
                        TinyDroneLog.write("VIDEO_WARN", "UDP 5000 video stalled >3s (reconnecting)");
                        mListener.onVideoStatus("视频重新连接中…");
                    }
                    continue;
                }
                if (packet.getLength() == HEADER_SIZE) {
                    ByteBuffer failure = ByteBuffer.wrap(packet.getData(), 0, HEADER_SIZE)
                            .order(ByteOrder.LITTLE_ENDIAN);
                    if ((failure.getInt() & 0xffffffffL) == 0xffffffffL)
                        mListener.onVideoStatus("摄像头采集异常");
                    continue;
                }
                if (packet.getLength() < HEADER_SIZE) continue;

                ByteBuffer header = ByteBuffer.wrap(packet.getData(), packet.getOffset(), HEADER_SIZE)
                        .order(ByteOrder.LITTLE_ENDIAN);
                long frameId = header.getInt() & 0xffffffffL;
                long totalSizeLong = header.getInt() & 0xffffffffL;
                int totalPackets = header.getShort() & 0xffff;
                int sequence = header.getShort() & 0xffff;
                int dataLength = header.getShort() & 0xffff;
                int actualLength = packet.getLength() - HEADER_SIZE;

                if (totalSizeLong < 4 || totalSizeLong > MAX_FRAME_SIZE || totalPackets == 0 ||
                        totalPackets > MAX_PACKETS ||
                        totalPackets != (totalSizeLong + PAYLOAD_SIZE - 1) / PAYLOAD_SIZE ||
                        sequence >= totalPackets || dataLength == 0 || dataLength > PAYLOAD_SIZE ||
                        dataLength != actualLength) {
                    long now = System.currentTimeMillis();
                    if (now - lastCompleteFrameAt > 3000 && now - lastProblemReportAt > 1000) {
                        lastProblemReportAt = now;
                        TinyDroneLog.write("VIDEO_WARN", "UDP 5000 invalid packet header >3s (reconnecting)");
                        mListener.onVideoStatus("视频重新连接中…");
                    }
                    continue;
                }

                if (frameId != currentFrameId) {
                    if (activeFrame != null) {
                        mFreeFrames.offer(activeFrame);
                    }
                    activeFrame = mFreeFrames.poll();
                    currentFrameId = frameId;
                    frameSize = (int) totalSizeLong;
                    expectedPackets = totalPackets;
                    receivedPackets = 0;
                    for (int i = 0; i < expectedPackets; i++) received[i] = false;
                }
                if (activeFrame == null || frameSize != (int) totalSizeLong ||
                        expectedPackets != totalPackets) continue;

                int offset = sequence * PAYLOAD_SIZE;
                if (offset < 0 || offset >= frameSize) continue;
                int expectedLength = Math.min(PAYLOAD_SIZE, frameSize - offset);
                if (dataLength != expectedLength || offset + dataLength > frameSize || received[sequence]) continue;
                System.arraycopy(packet.getData(), packet.getOffset() + HEADER_SIZE,
                        activeFrame.data, offset, dataLength);
                received[sequence] = true;
                receivedPackets++;

                if (receivedPackets == expectedPackets) {
                    activeFrame.length = frameSize;
                    if ((activeFrame.data[0] & 0xff) == 0xff && (activeFrame.data[1] & 0xff) == 0xd8 &&
                            (activeFrame.data[frameSize - 2] & 0xff) == 0xff &&
                            (activeFrame.data[frameSize - 1] & 0xff) == 0xd9) {
                        lastCompleteFrameAt = System.currentTimeMillis();
                        mReceivedFrameCounter.incrementAndGet();
                        FrameBuffer stale = mDecodeFrames.poll();
                        if (stale != null) mFreeFrames.offer(stale);
                        mDecodeFrames.offer(activeFrame);
                    } else {
                        mFreeFrames.offer(activeFrame);
                    }
                    activeFrame = null;
                    currentFrameId = -1;
                }
            }
        } catch (IOException e) {
            if (!isInterrupted()) {
                TinyDroneLog.write("VIDEO_ERR", "UDP 5000 video receive IOException", e);
                mListener.onVideoStatus("视频接收异常");
            }
        } finally {
            if (activeFrame != null) mFreeFrames.offer(activeFrame);
            DatagramSocket socket = mSocket;
            if (socket != null) socket.close();
            mSocket = null;
        }
    }

    /** Activity recreation can briefly leave the previous socket alive. */
    private DatagramSocket bindVideoSocket() {
        while (!isInterrupted()) {
            DatagramSocket candidate = null;
            try {
                candidate = new DatagramSocket(null);
                candidate.setReuseAddress(true);
                try {
                    candidate.setReceiveBufferSize(RECEIVE_BUFFER_SIZE);
                } catch (SocketException e) {
                    Log.w(TAG, "Large receive buffer unavailable; using system default", e);
                }
                candidate.bind(new InetSocketAddress(VIDEO_PORT));
                WifiLinkBooster.bindNewDatagramSocket(mAppContext, candidate);
                mSocket = candidate;
                return candidate;
            } catch (SocketException e) {
                Log.w(TAG, "UDP 5000 bind failed; retrying", e);
                if (candidate != null) candidate.close();
                try {
                    Thread.sleep(500);
                } catch (InterruptedException interrupted) {
                    interrupt();
                }
            }
        }
        return null;
    }

    private void startDecoder() {
        mDecoderThread = new Thread("TinyDrone-video-decode") {
            @Override
            public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY);
                BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
                // Full 24-bit ARGB_8888 precision for OpenGL 8x8 deblocking + AMD CAS shader
                decodeOptions.inPreferredConfig = Bitmap.Config.ARGB_8888;
                decodeOptions.inDither = false;
                decodeOptions.inMutable = true;
                final boolean usePool = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT);

                while (!isInterrupted()) {
                    FrameBuffer frame = null;
                    try {
                        frame = mDecodeFrames.take();
                        Bitmap pooled = usePool ? VideoBitmapPool.obtainForInBitmap() : null;
                        decodeOptions.inBitmap = pooled;
                        Bitmap bitmap;
                        try {
                            bitmap = BitmapFactory.decodeByteArray(
                                    frame.data, 0, frame.length, decodeOptions);
                        } catch (IllegalArgumentException mismatch) {
                            if (pooled != null && !pooled.isRecycled()) {
                                pooled.recycle();
                            }
                            decodeOptions.inBitmap = null;
                            bitmap = BitmapFactory.decodeByteArray(
                                    frame.data, 0, frame.length, decodeOptions);
                        }
                        decodeOptions.inBitmap = null;
                        if (bitmap != null) {
                            if (pooled != null && pooled != bitmap) {
                                VideoBitmapPool.release(pooled);
                            }
                            mListener.onVideoFrame(bitmap);
                        } else if (pooled != null) {
                            VideoBitmapPool.release(pooled);
                        }
                    } catch (InterruptedException e) {
                        interrupt();
                    } finally {
                        if (frame != null) mFreeFrames.offer(frame);
                    }
                }
            }
        };
        mDecoderThread.start();
    }
}
