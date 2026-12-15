package se.bitcraze.crazyfliecontrol2;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Persistent App connection, error, and 3-second video FPS diagnostics logger.
 * Writes in real time to Android/data/com.tinydrone.android/files/logs/TinyDrone.log
 * and supports 1-tap export to public Download/tiny-drone-app-YYYYMMDD-HHMMSS.log.
 */
public final class TinyDroneLog {
    private static final String TAG = "TinyDroneLog";
    private static final long MAX_LOG_BYTES = 1024L * 1024L;
    private static final Object LOCK = new Object();
    private static File sLogFile;
    private static Thread.UncaughtExceptionHandler sPreviousHandler;

    private TinyDroneLog() {
    }

    public static void initialize(Context context) {
        synchronized (LOCK) {
            if (sLogFile != null) return;
            File base = context.getExternalFilesDir("logs");
            if (base == null) base = new File(context.getFilesDir(), "logs");
            if (!base.exists() && !base.mkdirs()) {
                Log.e(TAG, "Cannot create log directory: " + base);
            }
            sLogFile = new File(base, "TinyDrone.log");
            rotateIfNeeded();
            write("APP", "TinyDrone started; Android " + Build.VERSION.RELEASE +
                    " (SDK " + Build.VERSION.SDK_INT + "), device " +
                    Build.MANUFACTURER + " " + Build.MODEL);

            sPreviousHandler = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread thread, Throwable throwable) {
                    write("CRASH", "Uncaught exception on thread " + thread.getName(), throwable);
                    if (sPreviousHandler != null) {
                        sPreviousHandler.uncaughtException(thread, throwable);
                    }
                }
            });
        }
    }

    public static String getPath() {
        synchronized (LOCK) {
            return sLogFile == null ? "not initialized" : sLogFile.getAbsolutePath();
        }
    }

    public static void write(String stage, String message) {
        write(stage, message, null);
    }

    public static void write(String stage, String message, Throwable throwable) {
        Log.i(TAG, stage + ": " + message, throwable);
        synchronized (LOCK) {
            if (sLogFile == null) return;
            rotateIfNeeded();
            FileOutputStream stream = null;
            try {
                stream = new FileOutputStream(sLogFile, true);
                String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
                        .format(new Date());
                StringBuilder line = new StringBuilder(timestamp)
                        .append(" [").append(Thread.currentThread().getName()).append("] ")
                        .append(stage).append(": ").append(message).append('\n');
                if (throwable != null) {
                    StringWriter stack = new StringWriter();
                    throwable.printStackTrace(new PrintWriter(stack));
                    line.append(stack.toString());
                }
                stream.write(line.toString().getBytes("UTF-8"));
                stream.flush();
            } catch (IOException e) {
                Log.e(TAG, "Cannot write persistent log", e);
            } finally {
                if (stream != null) {
                    try {
                        stream.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    /** Exports TinyDrone.log (and rotated history if present) directly to public Download/. */
    public static String exportToDownloads(Context context) {
        if (context == null) return null;
        byte[] snapshot;
        synchronized (LOCK) {
            if (sLogFile == null || !sLogFile.exists()) {
                return null;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream(65536);
            File prev = new File(sLogFile.getParentFile(), "TinyDrone.previous.log");
            if (prev.exists()) {
                appendFileBytes(prev, bos);
            }
            appendFileBytes(sLogFile, bos);
            snapshot = bos.toByteArray();
        }
        if (snapshot.length == 0) return null;

        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        String filename = "tiny-drone-app-" + ts + ".log";

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                values.put("relative_path", Environment.DIRECTORY_DOWNLOADS);
                Uri uri = null;
                try {
                    uri = resolver.insert(Uri.parse("content://media/external_primary/downloads"), values);
                } catch (Throwable ignored) {
                }
                if (uri == null) {
                    uri = resolver.insert(Uri.parse("content://media/external/downloads"), values);
                }
                if (uri != null) {
                    try (OutputStream out = resolver.openOutputStream(uri)) {
                        if (out != null) {
                            out.write(snapshot);
                            out.flush();
                            return "Download/" + filename;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dlDir != null && (dlDir.exists() || dlDir.mkdirs())) {
                File out = new File(dlDir, filename);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(snapshot);
                    fos.flush();
                }
                try {
                    MediaScannerConnection.scanFile(
                            context, new String[]{out.getAbsolutePath()}, new String[]{"text/plain"}, null);
                } catch (Throwable ignored) {
                }
                return "Download/" + filename;
            }
        } catch (Throwable ignored) {
        }
        return getPath();
    }

    private static void appendFileBytes(File f, ByteArrayOutputStream bos) {
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
        } catch (IOException ignored) {
        }
    }

    private static void rotateIfNeeded() {
        if (sLogFile == null || !sLogFile.exists() || sLogFile.length() < MAX_LOG_BYTES) return;
        File previous = new File(sLogFile.getParentFile(), "TinyDrone.previous.log");
        if (previous.exists() && !previous.delete()) Log.w(TAG, "Cannot delete old log");
        if (!sLogFile.renameTo(previous)) Log.w(TAG, "Cannot rotate log");
    }
}
