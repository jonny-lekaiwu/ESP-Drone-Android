package se.bitcraze.crazyfliecontrol2;

import android.graphics.Bitmap;
import android.os.Build;

import java.util.concurrent.ArrayBlockingQueue;

/**
 * Lock-free mutable ARGB_8888 Bitmap pool shared between UdpVideoReceiver (decoder)
 * and GlVideoSurfaceView (GL texture uploader). Eliminates ~18 MB/s per-frame Bitmap
 * allocations and GC pauses during 35 FPS 480x272 video streaming.
 */
public final class VideoBitmapPool {

    private static final int POOL_CAPACITY = 4;
    private static final int DEFAULT_POOL_WIDTH = 480;
    private static final int DEFAULT_POOL_HEIGHT = 272;

    private static final ArrayBlockingQueue<Bitmap> sPool =
            new ArrayBlockingQueue<>(POOL_CAPACITY);

    private VideoBitmapPool() {
    }

    public static Bitmap obtainForInBitmap() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
            return null;
        }
        Bitmap candidate;
        while ((candidate = sPool.poll()) != null) {
            if (!candidate.isRecycled() && candidate.isMutable()
                    && candidate.getConfig() == Bitmap.Config.ARGB_8888) {
                return candidate;
            }
        }
        try {
            return Bitmap.createBitmap(
                    DEFAULT_POOL_WIDTH, DEFAULT_POOL_HEIGHT, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError oom) {
            return null;
        }
    }

    public static void release(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT
                || !bitmap.isMutable()
                || bitmap.getConfig() != Bitmap.Config.ARGB_8888) {
            bitmap.recycle();
            return;
        }
        // Only pool buffers at least 480x272 (522,240 B) so any pooled buffer can
        // decode both 480x272 and 320x240 JPEGs without IllegalArgumentException.
        int minBytes = DEFAULT_POOL_WIDTH * DEFAULT_POOL_HEIGHT * 4;
        if (bitmap.getAllocationByteCount() < minBytes || !sPool.offer(bitmap)) {
            bitmap.recycle();
        }
    }

    public static void clear() {
        Bitmap bmp;
        while ((bmp = sPool.poll()) != null) {
            if (!bmp.isRecycled()) {
                bmp.recycle();
            }
        }
    }
}
