package se.bitcraze.crazyfliecontrol2;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.preference.PreferenceManager;
import android.provider.MediaStore;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import se.bitcraze.crazyfliecontrol.prefs.PreferencesActivity;

/**
 * Timestamped App runtime, connection, motor-check, and video FPS diagnostics logger.
 * Controlled together with flight CSV logging by KEY_PREF_AUTO_SAVE_LOG ("自动保存日志")
 * and written directly to public Download/TinyDrone-YYYYMMDD-HHmmss.log without overwriting.
 */
public final class TinyDroneLog {
    private static final String TAG = "TinyDroneLog";
    private static final long MAX_LOG_BYTES = 1024L * 1024L;
    private static final int MAX_PENDING_BYTES = 65536;
    private static final Object LOCK = new Object();

    private static Context sAppContext;
    private static boolean sInitialized;
    private static boolean sEnabled = true;
    private static OutputStream sLogStream;
    private static File sCurrentDirectFile;
    private static String sCurrentDisplayPath = "";
    private static String sLastBaseName = "";
    private static int sSameSecondSeq = 1;
    private static long sWrittenBytes = 0L;
    private static final ByteArrayOutputStream sPendingBuffer = new ByteArrayOutputStream(4096);
    private static Thread.UncaughtExceptionHandler sPreviousHandler;

    private TinyDroneLog() {
    }

    public static void initialize(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            if (sInitialized) return;
            sAppContext = context.getApplicationContext();
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(sAppContext);
            sEnabled = prefs.getBoolean(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG, true);
            sInitialized = true;

            sPreviousHandler = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread thread, Throwable throwable) {
                    write("CRASH", "Uncaught exception on thread " + thread.getName(), throwable);
                    flushAndCloseLocked();
                    if (sPreviousHandler != null) {
                        sPreviousHandler.uncaughtException(thread, throwable);
                    }
                }
            });

            if (sEnabled) {
                write("APP", "TinyDrone started; Android " + Build.VERSION.RELEASE +
                        " (SDK " + Build.VERSION.SDK_INT + "), device " +
                        Build.MANUFACTURER + " " + Build.MODEL);
            }
        }
    }

    public static void setEnabled(Context context, boolean enabled) {
        synchronized (LOCK) {
            if (context != null && sAppContext == null) {
                sAppContext = context.getApplicationContext();
            }
            if (sEnabled == enabled) {
                if (enabled && sLogStream == null && sPendingBuffer.size() > 0) {
                    ensureStreamOpenLocked();
                }
                return;
            }
            if (!enabled) {
                sEnabled = false;
                sPendingBuffer.reset();
                flushAndCloseLocked();
            } else {
                sEnabled = true;
                sPendingBuffer.reset();
                openNewSessionStreamLocked();
                write("APP", "Auto-save log enabled; Android " + Build.VERSION.RELEASE +
                        " (SDK " + Build.VERSION.SDK_INT + "), device " +
                        Build.MANUFACTURER + " " + Build.MODEL);
            }
        }
    }

    public static boolean isEnabled() {
        synchronized (LOCK) {
            return sEnabled;
        }
    }

    public static String getPath() {
        synchronized (LOCK) {
            if (!sEnabled) {
                return "已关闭（开启「自动保存日志」后保存至 Download/TinyDrone-时间戳.log）";
            }
            if (sCurrentDisplayPath != null && !sCurrentDisplayPath.isEmpty()) {
                return sCurrentDisplayPath;
            }
            return "Download/TinyDrone-<时间戳>.log";
        }
    }

    public static void retryFlushPending() {
        synchronized (LOCK) {
            if (!sEnabled) return;
            if (sLogStream == null && sPendingBuffer.size() > 0) {
                ensureStreamOpenLocked();
            }
        }
    }

    public static void write(String stage, String message) {
        write(stage, message, null);
    }

    public static void write(String stage, String message, Throwable throwable) {
        Log.i(TAG, stage + ": " + message, throwable);
        synchronized (LOCK) {
            if (!sInitialized || !sEnabled) return;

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
            byte[] data;
            try {
                data = line.toString().getBytes("UTF-8");
            } catch (IOException e) {
                return;
            }

            if (sLogStream != null && sWrittenBytes >= MAX_LOG_BYTES) {
                flushAndCloseLocked();
            }
            ensureStreamOpenLocked();

            if (sLogStream != null) {
                try {
                    sLogStream.write(data);
                    sLogStream.flush();
                    sWrittenBytes += data.length;
                    return;
                } catch (IOException e) {
                    Log.w(TAG, "Download log stream write failed, falling back to buffer", e);
                    flushAndCloseLocked();
                }
            }

            if (sPendingBuffer.size() + data.length <= MAX_PENDING_BYTES) {
                sPendingBuffer.write(data, 0, data.length);
            }
        }
    }

    /** Flushes active Download log file or reports its Download/ path. */
    public static String exportToDownloads(Context context) {
        synchronized (LOCK) {
            if (context != null && sAppContext == null) {
                sAppContext = context.getApplicationContext();
            }
            if (!sEnabled) {
                return null;
            }
            ensureStreamOpenLocked();
            if (sLogStream != null) {
                try {
                    sLogStream.flush();
                } catch (IOException ignored) {
                }
                if (sCurrentDirectFile != null && sAppContext != null) {
                    try {
                        MediaScannerConnection.scanFile(
                                sAppContext,
                                new String[]{sCurrentDirectFile.getAbsolutePath()},
                                new String[]{"text/plain"}, null);
                    } catch (Throwable ignored) {
                    }
                }
                return sCurrentDisplayPath;
            }
            return null;
        }
    }

    private static void ensureStreamOpenLocked() {
        if (sLogStream != null || sAppContext == null || !sEnabled) return;
        openNewSessionStreamLocked();
        if (sLogStream != null && sPendingBuffer.size() > 0) {
            try {
                byte[] pending = sPendingBuffer.toByteArray();
                sLogStream.write(pending);
                sLogStream.flush();
                sWrittenBytes += pending.length;
                sPendingBuffer.reset();
            } catch (IOException e) {
                flushAndCloseLocked();
            }
        }
    }

    private static String nextUniqueTimestampFilenameLocked(File checkDir) {
        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        String base = "TinyDrone-" + ts;
        if (base.equals(sLastBaseName)) {
            sSameSecondSeq++;
        } else {
            sLastBaseName = base;
            sSameSecondSeq = 1;
        }
        int seq = sSameSecondSeq;
        while (true) {
            String candidate = (seq <= 1) ? (base + ".log") : (base + "-" + seq + ".log");
            if (checkDir == null || !new File(checkDir, candidate).exists()) {
                sSameSecondSeq = seq;
                return candidate;
            }
            seq++;
        }
    }

    private static void openNewSessionStreamLocked() {
        flushAndCloseLocked();
        if (sAppContext == null) return;

        if (Build.VERSION.SDK_INT >= 29) {
            String filename = nextUniqueTimestampFilenameLocked(null);
            try {
                ContentResolver resolver = sAppContext.getContentResolver();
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
                    OutputStream out = null;
                    try {
                        out = resolver.openOutputStream(uri, "wa");
                    } catch (Throwable ignored) {
                        out = resolver.openOutputStream(uri);
                    }
                    if (out != null) {
                        sLogStream = out;
                        sCurrentDirectFile = null;
                        sCurrentDisplayPath = "Download/" + filename;
                        sWrittenBytes = 0L;
                        return;
                    }
                }
            } catch (Throwable e) {
                Log.w(TAG, "MediaStore Download log open failed", e);
            }
        }

        try {
            File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dlDir != null && (dlDir.exists() || dlDir.mkdirs())) {
                String filename = nextUniqueTimestampFilenameLocked(dlDir);
                File outFile = new File(dlDir, filename);
                sLogStream = new FileOutputStream(outFile, true);
                sCurrentDirectFile = outFile;
                sCurrentDisplayPath = "Download/" + outFile.getName();
                sWrittenBytes = 0L;
                try {
                    MediaScannerConnection.scanFile(
                            sAppContext,
                            new String[]{outFile.getAbsolutePath()},
                            new String[]{"text/plain"}, null);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "Direct Download log open deferred (awaiting storage permission)", e);
        }
    }

    private static void flushAndCloseLocked() {
        if (sLogStream != null) {
            try {
                sLogStream.flush();
            } catch (IOException ignored) {
            }
            try {
                sLogStream.close();
            } catch (IOException ignored) {
            }
            sLogStream = null;
        }
        if (sCurrentDirectFile != null && sAppContext != null) {
            try {
                MediaScannerConnection.scanFile(
                        sAppContext,
                        new String[]{sCurrentDirectFile.getAbsolutePath()},
                        new String[]{"text/plain"}, null);
            } catch (Throwable ignored) {
            }
        }
        sCurrentDirectFile = null;
        sWrittenBytes = 0L;
    }
}
