package se.bitcraze.crazyfliecontrol2;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Automatic 47-column flight CSV logger synchronized 1-to-1 with web_remote.html
 * (tiny-drone-app-YYYYMMDD-HHMMSS.csv saved directly to Android Downloads).
 */
public final class PosHoldCsvLogger {

    public static final String PH_CSV_HEADER =
            "pc_iso,uptime_ms,event,mode,phase,reason,tgt_x,tgt_y,tgt_z,"
            + "est_x,est_y,est_z,est_vx,est_vy,est_vz,roll,pitch,yaw,"
            + "cmd_thrust,cmd_roll,cmd_pitch,cmd_yaw,m1,m2,m3,m4,"
            + "tof_mm,tof_raw_mm,tof_status,tof_ok,tof_poll_ms,tof_valid_ms,tof_ekf_ms,"
            + "flow_mot,flow_squal,flow_shutter,flow_dx,flow_dy,flow_poll_ms,flow_mot_ms,"
            + "battery_v,link_age_ms,stick_thr,stick_roll,stick_pitch,stick_yaw,"
            + "xy_intent,err_x,err_y,err_xy,"
            + "mc_state,mc_flags,mc_vib1,mc_vib2,mc_vib3,mc_vib4,mc_sag1,mc_sag2,mc_sag3,mc_sag4";

    private static final int MAX_ROWS = 12000;

    private final List<String> mRows = new ArrayList<>();
    private boolean mAutoLogging;
    private boolean mSavedCurrentSession;
    private boolean mSawActiveFlight;
    private String mSessionFilename = "";
    private Double mPrevLoggedTgtX;
    private Double mPrevLoggedTgtY;
    private long mLastManualMoveAtMs;

    public synchronized boolean isAutoLogging() {
        return mAutoLogging;
    }

    public synchronized boolean isSavedCurrentSession() {
        return mSavedCurrentSession;
    }

    public synchronized boolean hasSeenActiveFlight() {
        return mSawActiveFlight;
    }

    public synchronized String getSessionFilename() {
        return mSessionFilename;
    }

    public synchronized int getRecordedRowCount() {
        return Math.max(0, mRows.size() - 1);
    }

    public synchronized void cancelLogging() {
        mAutoLogging = false;
    }

    public synchronized void resetSessionFlags() {
        mAutoLogging = false;
        mSavedCurrentSession = false;
        mSawActiveFlight = false;
    }

    public synchronized String startAutoTakeoffSession(Context context,
                                                       PosHoldTelemetry lastTelemetry,
                                                       int stickThr,
                                                       float stickRoll,
                                                       float stickPitch,
                                                       float stickYaw) {
        if (mAutoLogging && !mSavedCurrentSession && mRows.size() > 1) {
            finishAndSave(context, lastTelemetry, "auto_save_prev_session",
                    stickThr, stickRoll, stickPitch, stickYaw);
        }
        mSessionFilename = "tiny-drone-app-" + formatTimestampForFile() + ".csv";
        mRows.clear();
        mRows.add(PH_CSV_HEADER);
        mAutoLogging = true;
        mSavedCurrentSession = false;
        mSawActiveFlight = false;
        mPrevLoggedTgtX = null;
        mPrevLoggedTgtY = null;
        mLastManualMoveAtMs = 0L;
        if (lastTelemetry != null) {
            appendRowLocked(lastTelemetry, "cmd_takeoff", stickThr, stickRoll, stickPitch, stickYaw);
        }
        return mSessionFilename;
    }

    public synchronized void appendEventIfLogging(PosHoldTelemetry telemetry,
                                                  String eventTag,
                                                  int stickThr,
                                                  float stickRoll,
                                                  float stickPitch,
                                                  float stickYaw) {
        if (!mAutoLogging || telemetry == null) return;
        appendRowLocked(telemetry, eventTag, stickThr, stickRoll, stickPitch, stickYaw);
    }

    /**
     * Records a telemetry tick and returns the saved filename if this sample triggered an auto-save
     * (landing, estop, or takeoff rejection); returns null otherwise.
     */
    public synchronized String onTelemetrySample(Context context,
                                                 PosHoldTelemetry data,
                                                 int stickThr,
                                                 float stickRoll,
                                                 float stickPitch,
                                                 float stickYaw) {
        if (!mAutoLogging || data == null) return null;
        appendRowLocked(data, "", stickThr, stickRoll, stickPitch, stickYaw);
        if (data.posholdPhase >= PosHoldTelemetry.PHASE_SPINUP
                && data.posholdPhase <= PosHoldTelemetry.PHASE_LANDING) {
            mSawActiveFlight = true;
        }
        if (data.cmdAck == 2 && !mSawActiveFlight
                && data.posholdPhase == PosHoldTelemetry.PHASE_GROUND) {
            return finishAndSave(context, data, "takeoff_rejected",
                    stickThr, stickRoll, stickPitch, stickYaw);
        }
        if (mSawActiveFlight && (data.posholdPhase == PosHoldTelemetry.PHASE_GROUND
                || data.posholdPhase == PosHoldTelemetry.PHASE_ESTOP)) {
            String evt = (data.posholdPhase == PosHoldTelemetry.PHASE_ESTOP)
                    ? "auto_save_estop" : "auto_save_landed";
            return finishAndSave(context, data, evt,
                    stickThr, stickRoll, stickPitch, stickYaw);
        }
        return null;
    }

    public synchronized String finishAndSave(Context context,
                                             PosHoldTelemetry lastTelemetry,
                                             String finalEvent,
                                             int stickThr,
                                             float stickRoll,
                                             float stickPitch,
                                             float stickYaw) {
        if (!mAutoLogging || mSavedCurrentSession) return null;
        if (lastTelemetry != null && finalEvent != null && !finalEvent.isEmpty()) {
            appendRowLocked(lastTelemetry, finalEvent, stickThr, stickRoll, stickPitch, stickYaw);
        }
        if (mRows.size() <= 1) return null;
        mSavedCurrentSession = true;
        mAutoLogging = false;
        String name = (mSessionFilename == null || mSessionFilename.isEmpty())
                ? ("tiny-drone-app-" + formatTimestampForFile() + ".csv")
                : mSessionFilename;
        StringBuilder sb = new StringBuilder(mRows.size() * 180);
        sb.append('\uFEFF');
        for (String row : mRows) {
            sb.append(row).append('\n');
        }
        return saveCsvToDownloads(context, name, sb.toString());
    }

    public synchronized String buildCurrentCsvText() {
        StringBuilder sb = new StringBuilder(mRows.size() * 180);
        for (String row : mRows) {
            sb.append(row).append('\n');
        }
        return sb.toString();
    }

    private void appendRowLocked(PosHoldTelemetry d,
                                 String eventTag,
                                 int stickThr,
                                 float stickRoll,
                                 float stickPitch,
                                 float stickYaw) {
        String motHex = String.format(Locale.US, "0x%02X", d.flowMotion & 0xff);
        int phNum = d.posholdPhase;
        double txNum = d.posholdTargetX;
        double tyNum = d.posholdTargetY;
        double exNum = d.estX;
        double eyNum = d.estY;
        long nowWall = System.currentTimeMillis();

        String xyIntent = "GROUND";
        if (phNum == PosHoldTelemetry.PHASE_TAKEOFF && d.flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
            xyIntent = "AUTO_TAKEOFF";
            mPrevLoggedTgtX = txNum;
            mPrevLoggedTgtY = tyNum;
        } else if (phNum == PosHoldTelemetry.PHASE_LANDING) {
            xyIntent = "AUTO_LAND";
            mPrevLoggedTgtX = txNum;
            mPrevLoggedTgtY = tyNum;
        } else if ((phNum == PosHoldTelemetry.PHASE_TAKEOFF || phNum == PosHoldTelemetry.PHASE_HOVER)
                && d.flightMode == PosHoldTelemetry.FLIGHT_MODE_ALTHOLD) {
            xyIntent = (Math.abs(stickRoll) > 0.50f || Math.abs(stickPitch) > 0.50f)
                    ? "ALTHOLD_MANUAL"
                    : (phNum == PosHoldTelemetry.PHASE_TAKEOFF ? "AUTO_TAKEOFF" : "ALTHOLD_LEVEL");
        } else if (phNum == PosHoldTelemetry.PHASE_TAKEOFF) {
            xyIntent = "AUTO_TAKEOFF";
        } else if (phNum == PosHoldTelemetry.PHASE_HOVER) {
            boolean stickActive = Math.abs(stickRoll) > 1.20f || Math.abs(stickPitch) > 1.20f;
            boolean tgtMoved = isFinite(txNum) && isFinite(tyNum)
                    && mPrevLoggedTgtX != null && mPrevLoggedTgtY != null
                    && Math.hypot(txNum - mPrevLoggedTgtX, tyNum - mPrevLoggedTgtY) > 0.0005;
            mPrevLoggedTgtX = txNum;
            mPrevLoggedTgtY = tyNum;
            if (stickActive) {
                mLastManualMoveAtMs = nowWall;
                xyIntent = "MANUAL_MOVE";
            } else if (tgtMoved) {
                mLastManualMoveAtMs = nowWall;
                xyIntent = "MANUAL_BRAKE";
            } else if (nowWall - mLastManualMoveAtMs < 1000L) {
                xyIntent = "MANUAL_BRAKE";
            } else {
                xyIntent = "HOLD_LOCKED";
            }
        } else {
            mPrevLoggedTgtX = null;
            mPrevLoggedTgtY = null;
        }

        boolean hasXY = isFinite(txNum) && isFinite(tyNum) && isFinite(exNum) && isFinite(eyNum);
        double errX = hasXY ? (exNum - txNum) : Double.NaN;
        double errY = hasXY ? (eyNum - tyNum) : Double.NaN;
        double errXY = hasXY ? Math.hypot(errX, errY) : Double.NaN;

        String row = formatIsoNow() + ","
                + d.uptimeMs + ","
                + (eventTag == null ? "" : eventTag) + ","
                + d.flightMode + ","
                + d.posholdPhase + ","
                + d.posholdReason + ","
                + fmtNum(d.posholdTargetX, 3) + ","
                + fmtNum(d.posholdTargetY, 3) + ","
                + fmtNum(d.posholdTargetZ, 3) + ","
                + fmtNum(d.estX, 3) + ","
                + fmtNum(d.estY, 3) + ","
                + fmtNum(d.estZ, 3) + ","
                + fmtNum(d.estVx, 3) + ","
                + fmtNum(d.estVy, 3) + ","
                + fmtNum(d.estVz, 3) + ","
                + fmtNum(d.roll, 2) + ","
                + fmtNum(d.pitch, 2) + ","
                + fmtNum(d.yaw, 2) + ","
                + fmtNum(d.cmdThrust, 0) + ","
                + fmtNum(d.cmdRoll, 0) + ","
                + fmtNum(d.cmdPitch, 0) + ","
                + fmtNum(d.cmdYaw, 0) + ","
                + d.m1 + "," + d.m2 + "," + d.m3 + "," + d.m4 + ","
                + d.tofMm + "," + d.tofRawMm + "," + d.tofRawStatus + "," + d.tofOk + ","
                + d.tofPollAgeMs + "," + d.tofValidAgeMs + "," + d.tofEkfAgeMs + ","
                + motHex + "," + d.flowSqual + "," + d.flowShutter + ","
                + d.flowDx + "," + d.flowDy + "," + d.flowPollAgeMs + "," + d.flowMotionAgeMs + ","
                + fmtNum(d.battery, 3) + ","
                + d.linkAgeMs + ","
                + stickThr + ","
                + fmtNum(stickRoll, 2) + ","
                + fmtNum(stickPitch, 2) + ","
                + fmtNum(stickYaw, 2) + ","
                + xyIntent + ","
                + fmtNum(errX, 3) + ","
                + fmtNum(errY, 3) + ","
                + fmtNum(errXY, 3) + ","
                + d.mcState + ","
                + d.mcFlags + ","
                + d.mcVib[0] + "," + d.mcVib[1] + "," + d.mcVib[2] + "," + d.mcVib[3] + ","
                + d.mcSag[0] + "," + d.mcSag[1] + "," + d.mcSag[2] + "," + d.mcSag[3];

        mRows.add(row);
        if (mRows.size() > MAX_ROWS) {
            mRows.remove(1);
        }
    }

    private static boolean isFinite(double v) {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    private static String fmtNum(double val, int digits) {
        if (!isFinite(val)) return "";
        return String.format(Locale.US, "%." + digits + "f", val);
    }

    public static String formatTimestampForFile() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        return sdf.format(new Date());
    }

    private static String formatIsoNow() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(new Date());
    }

    private static File resolveUniqueFile(File dir, String filename) {
        File candidate = new File(dir, filename);
        if (!candidate.exists()) {
            return candidate;
        }
        int dot = filename.lastIndexOf('.');
        String stem = (dot > 0) ? filename.substring(0, dot) : filename;
        String ext = (dot > 0) ? filename.substring(dot) : "";
        for (int n = 2; n <= 999; n++) {
            File next = new File(dir, stem + "-" + n + ext);
            if (!next.exists()) {
                return next;
            }
        }
        return new File(dir, stem + "-" + System.currentTimeMillis() + ext);
    }

    public static String saveFileToDownloads(Context context, File sourceFile, String filename) {
        if (context == null || sourceFile == null || !sourceFile.exists() || sourceFile.length() <= 0L) {
            return null;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.min(sourceFile.length(), 1024 * 1024));
        byte[] buf = new byte[8192];
        try (java.io.FileInputStream fis = new java.io.FileInputStream(sourceFile)) {
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
        } catch (IOException e) {
            return null;
        }
        try {
            return saveCsvToDownloads(context, filename, bos.toString("UTF-8"));
        } catch (IOException e) {
            return null;
        }
    }

    public static String saveCsvToDownloads(Context context, String filename, String csvContent) {
        if (context == null) return filename;
        byte[] bytes;
        try {
            bytes = csvContent.getBytes("UTF-8");
        } catch (IOException e) {
            return filename;
        }

        // Write directly to public Downloads directory with unique timestamped filename (never overwrites)
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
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
                            out.write(bytes);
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
                File out = resolveUniqueFile(dlDir, filename);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(bytes);
                    fos.flush();
                }
                try {
                    MediaScannerConnection.scanFile(
                            context, new String[]{out.getAbsolutePath()}, new String[]{"text/csv"}, null);
                } catch (Throwable ignored) {
                }
                return "Download/" + out.getName();
            }
        } catch (Throwable ignored) {
        }
        try {
            File extDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (extDir != null && (extDir.exists() || extDir.mkdirs())) {
                File out = resolveUniqueFile(extDir, filename);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(bytes);
                    fos.flush();
                    return "Android/data/" + context.getPackageName() + "/files/Download/" + out.getName();
                }
            }
        } catch (Throwable ignored) {
        }
        return filename;
    }
}
