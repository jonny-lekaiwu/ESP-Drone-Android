package se.bitcraze.crazyfliecontrol2;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/**
 * Exact firmware telemetry, feature metadata, phase/reason labels, and assisted-flight
 * control math synchronized 1-to-1 with Tiny-Drone wifi_esp32.c and web_remote.html.
 */
public final class PosHoldTelemetry {

    public static final int FLIGHT_MODE_STABILIZE = 0x00;
    public static final int FLIGHT_MODE_ALTHOLD = 0x01;
    public static final int FLIGHT_MODE_POSHOLD = 0x02;

    public static final int PHASE_GROUND = 0;
    public static final int PHASE_SPINUP = 1;
    public static final int PHASE_TAKEOFF = 2;
    public static final int PHASE_HOVER = 3;
    public static final int PHASE_LANDING = 4;
    public static final int PHASE_ESTOP = 5;

    public static final int CMD_PING = 0;
    public static final int CMD_TAKEOFF = 1;
    public static final int CMD_LAND = 2;
    public static final int CMD_ESTOP = 3;
    public static final int CMD_CLEAR_ESTOP = 4;
    public static final int CMD_PDCA_LEARN_OFF = 5;
    public static final int CMD_PDCA_LEARN_ON = 6;
    public static final int CMD_ARM_IDLE = 7;

    public static final int ALT_HOLD_DESCEND_MAX = 27766;
    public static final int ALT_HOLD_CENTER = 32767;
    public static final int ALT_HOLD_ASCEND_MIN = 37768;
    public static final float ALT_HOLD_DEFAULT_DEADZONE = 0.10f;

    public static final int WS_POSHOLD_TELEM_MAGIC = 0x4C485054;
    public static final int WS_POSHOLD_TELEM_SIZE = 120;

    public static final String[] POSHOLD_PHASE_LABELS = {
            "待命", "怠速", "起飞中", "定点悬停", "降落中", "急停锁定"
    };
    public static final String[] ALTHOLD_PHASE_LABELS = {
            "待命", "怠速", "起飞中", "定高悬停", "降落中", "急停锁定"
    };

    public long uptimeMs;
    public int flightMode;
    public int altSensorCfg;
    public int posholdPhase;
    public int posholdReason;
    public int ridState;
    public boolean altitudeHolding;
    public int armedIdleMs;
    public int tofRawStatus;
    public int tofOk;
    public int flowMotion;
    public int flowSqual;
    public int cmdAck;
    public int m1;
    public int m2;
    public int m3;
    public int m4;
    public int tofMm;
    public int tofRawMm;
    public int tofPollAgeMs;
    public int tofValidAgeMs;
    public int tofEkfAgeMs;
    public int flowShutter;
    public int flowDx;
    public int flowDy;
    public int flowPollAgeMs;
    public int flowMotionAgeMs;
    public int linkAgeMs;
    public float battery;
    public float relativeHeight;
    public float posholdTargetX;
    public float posholdTargetY;
    public float posholdTargetZ;
    public float estX;
    public float estY;
    public float estZ;
    public float estVx;
    public float estVy;
    public float estVz;
    public float roll;
    public float pitch;
    public float yaw;
    public float cmdThrust;
    public float cmdRoll;
    public float cmdPitch;
    public float cmdYaw;
    public int mcSeq;
    public int mcState;
    public int mcFlags;
    public final int[] mcVib = new int[4];
    public final int[] mcSag = new int[4];

    private static final String[] MOTOR_POS_NAMES = {
            "右前M1(B桨)", "右后M2(A桨)", "左后M3(B桨)", "左前M4(A桨)"
    };

    public static final class FeaturesInfo {
        public String version = "";
        public int flightMode = FLIGHT_MODE_STABILIZE;
        public int altSensorCfg = 0;
        public boolean camera = false;
        public boolean wsVideo = false;
        public boolean pdcaLearning = false;
        public boolean pdcaHasNvs = false;
        public boolean adaptiveQs = true;
        public boolean webWidescreen = true;
        public boolean udpAppWidescreen = true;

        public static FeaturesInfo parseJson(String jsonText) {
            if (jsonText == null || jsonText.isEmpty()) return null;
            try {
                JSONObject obj = new JSONObject(jsonText);
                FeaturesInfo info = new FeaturesInfo();
                info.version = obj.optString("version", "");
                info.flightMode = obj.optInt("flightMode", FLIGHT_MODE_STABILIZE);
                info.altSensorCfg = obj.optInt("altSensorCfg", 0);
                info.camera = obj.optBoolean("camera", false);
                info.wsVideo = obj.optBoolean("wsVideo", false);
                info.pdcaLearning = obj.optBoolean("pdcaLearning", false);
                info.pdcaHasNvs = obj.optBoolean("pdcaHasNvs", false);
                info.adaptiveQs = obj.optBoolean("adaptiveQs", true);
                info.webWidescreen = obj.optBoolean("webWidescreen", true);
                info.udpAppWidescreen = obj.optBoolean("udpAppWidescreen", info.webWidescreen);
                return info;
            } catch (JSONException e) {
                return null;
            }
        }
    }

    public static boolean isAssistedMode(int mode) {
        return mode == FLIGHT_MODE_ALTHOLD || mode == FLIGHT_MODE_POSHOLD;
    }

    public static String altSensorShortTag(int cfg) {
        if (cfg == 3) return "气压+ToF";
        if (cfg == 2) return "ToF";
        if (cfg == 1) return "气压计";
        return "融合";
    }

    public static String altSensorFullTag(int cfg) {
        if (cfg == 3) return "气压+ToF融合";
        if (cfg == 2) return "单ToF";
        if (cfg == 1) return "单气压计";
        return "高度融合";
    }

    public static String reasonLabel(int reason) {
        switch (reason) {
            case 1: return "当前非定高/定点模式";
            case 2: return "已触发急停（空中急停将停桨坠落）";
            case 3: return "检测到翻滚/跌落保护";
            case 4: return "电机激活锁定";
            case 5: return "电池电量过低";
            case 6: return "机身倾斜过大，请放平后起飞";
            case 7: return "ToF测距失效或超时";
            case 8: return "光流传感器无通信";
            case 9: return "起飞超时未离地，已安全中止";
            case 10: return "手动降落";
            case 11: return "控制链路超时，自动降落";
            case 12: return "已确认落地并停桨";
            case 13: return "ToF传感器I2C无响应";
            case 14: return "离地高度过高(>0.45m)，请放平地面起飞";
            case 15: return "检测到桨叶/电机异常，已2ms断电保护（请检查正反桨与电机安装）";
            case 16: return "气压计基准采集中，请平放静置约1秒后重试";
            case 17: return "超过单ToF有效量程，正在自动缓降恢复测距";
            default: return "";
        }
    }

    public static boolean isHardTakeoffFault(int reason) {
        return reason == 2 || reason == 3 || reason == 4 || reason == 5
                || reason == 6 || reason == 13 || reason == 14 || reason == 15;
    }

    public static int computeAssistedThrust(float input, float deadzone) {
        float dz = (deadzone >= 0.0f && deadzone < 0.9f) ? deadzone : ALT_HOLD_DEFAULT_DEADZONE;
        if (input < -dz) {
            float scale = (input + 1.0f) / (1.0f - dz);
            float clamped = Math.max(0.0f, Math.min(1.0f, scale));
            return Math.round(clamped * ALT_HOLD_DESCEND_MAX);
        }
        if (input > dz) {
            float scale = (input - dz) / (1.0f - dz);
            float clamped = Math.max(0.0f, Math.min(1.0f, scale));
            return Math.round(ALT_HOLD_ASCEND_MIN + clamped * (65535 - ALT_HOLD_ASCEND_MIN));
        }
        return ALT_HOLD_CENTER;
    }

    public static float computeAssistedYawDegS(float normX, float normY,
                                               boolean yawLocked, int phase, float maxYawDegS) {
        if (yawLocked || phase != PHASE_HOVER) {
            return 0.0f;
        }
        float effNormX = normX;
        if (Math.abs(normY) > 0.18f) {
            float absX = Math.abs(normX);
            if (absX <= 0.30f) {
                effNormX = 0.0f;
            } else {
                float scaled = Math.min(1.0f, (absX - 0.30f) / 0.70f);
                effNormX = Math.copySign(scaled, normX);
            }
        }
        return effNormX * maxYawDegS;
    }

    public static float clampAssistedAngleDeg(float stickDeg, float trimDeg,
                                              int flightMode, int phase) {
        boolean isPosHold = (flightMode == FLIGHT_MODE_POSHOLD);
        if (isPosHold && (phase == PHASE_SPINUP || phase == PHASE_TAKEOFF || phase == PHASE_LANDING)) {
            return 0.0f;
        }
        float effTrim = isPosHold ? 0.0f : trimDeg;
        return Math.max(-15.0f, Math.min(15.0f, stickDeg + effTrim));
    }

    public double currentEstimatedHeightM() {
        if (!Float.isNaN(estZ) && !Float.isInfinite(estZ)) {
            return Math.max(0.0, estZ);
        }
        if (tofOk == 1 && tofMm >= 0) {
            return Math.max(0.0, tofMm * 0.001);
        }
        if (!Float.isNaN(relativeHeight) && !Float.isInfinite(relativeHeight)) {
            return Math.max(0.0, relativeHeight);
        }
        return 0.0;
    }

    public String formatHudModeLabel(int currentThrottleCmd) {
        boolean isPosHold = (flightMode == FLIGHT_MODE_POSHOLD);
        boolean isAltHold = (flightMode == FLIGHT_MODE_ALTHOLD);
        if (!isPosHold && !isAltHold) {
            if (posholdPhase == PHASE_ESTOP) {
                return "急停锁定";
            }
            if (posholdPhase == PHASE_GROUND && armedIdleMs > 0) {
                String tag = armedIdleMs > 4940 ? "自稳体检" : "自稳怠速";
                return String.format(Locale.US, "%s %.1fs", tag, armedIdleMs / 1000.0f);
            }
            return currentThrottleCmd >= 1000 ? "自稳手动" : "自稳待命";
        }
        if (posholdPhase == PHASE_GROUND && armedIdleMs > 0) {
            boolean checking = armedIdleMs > 4940;
            String tag = isPosHold ? (checking ? "定点体检" : "定点怠速")
                    : (checking ? "定高体检" : "定高怠速");
            return String.format(Locale.US, "%s %.1fs", tag, armedIdleMs / 1000.0f);
        }
        if (posholdPhase == PHASE_GROUND) {
            return isPosHold ? "定点待命" : "定高待命";
        }
        String[] labels = isPosHold ? POSHOLD_PHASE_LABELS : ALTHOLD_PHASE_LABELS;
        String phaseLabel = (posholdPhase >= 0 && posholdPhase < labels.length)
                ? labels[posholdPhase] : "未知";
        if (isAltHold && posholdPhase == PHASE_HOVER) {
            if (currentThrottleCmd <= ALT_HOLD_DESCEND_MAX) {
                phaseLabel = "定高下降";
            } else if (currentThrottleCmd >= ALT_HOLD_ASCEND_MIN) {
                phaseLabel = "定高上升";
            }
        }
        return phaseLabel;
    }

    public String formatAltitudeBadge(int resolvedAltSensorCfg, int currentThrottleCmd) {
        boolean isPosHold = (flightMode == FLIGHT_MODE_POSHOLD);
        boolean isAltHold = (flightMode == FLIGHT_MODE_ALTHOLD);
        if (flightMode == FLIGHT_MODE_STABILIZE) {
            String rStr = Float.isNaN(roll) ? "--" : String.format(Locale.US, "%.1f", roll);
            String pStr = Float.isNaN(pitch) ? "--" : String.format(Locale.US, "%.1f", pitch);
            return String.format(Locale.US,
                    "模式:自稳手动 | 姿态R/P:%s°/%s° | M:%d/%d/%d/%d%s",
                    rStr, pStr, m1, m2, m3, m4, recSuffix);
        }
        int effCfg = (resolvedAltSensorCfg >= 1 && resolvedAltSensorCfg <= 3)
                ? resolvedAltSensorCfg : altSensorCfg;
        String modePrefix = isPosHold ? "定点" : ("定高(" + altSensorShortTag(effCfg) + ")");
        if (posholdPhase == PHASE_GROUND && armedIdleMs > 0) {
            String stage = armedIdleMs > 4940 ? "体检中" : "怠速";
            return String.format(Locale.US, "%s-%s %.1fs", modePrefix, stage, armedIdleMs / 1000.0f);
        }
        String[] labels = isPosHold ? POSHOLD_PHASE_LABELS : ALTHOLD_PHASE_LABELS;
        String phaseLabel = (posholdPhase >= 0 && posholdPhase < labels.length)
                ? labels[posholdPhase] : "未知";
        if (isAltHold && posholdPhase == PHASE_HOVER) {
            if (currentThrottleCmd <= ALT_HOLD_DESCEND_MAX) {
                phaseLabel = "定高下降";
            } else if (currentThrottleCmd >= ALT_HOLD_ASCEND_MIN) {
                phaseLabel = "定高上升";
            }
        }
        String targetText = "";
        if (!Float.isNaN(posholdTargetZ) && !Float.isInfinite(posholdTargetZ)
                && posholdPhase >= PHASE_TAKEOFF && posholdPhase <= PHASE_LANDING) {
            targetText = String.format(Locale.US, " T:%.2fm", posholdTargetZ);
        }
        return modePrefix + "-" + phaseLabel + targetText;
    }

    public String formatDetailDiag(int resolvedAltSensorCfg,
                                   boolean pdcaLearningEnabled,
                                   boolean autoLogging,
                                   int recordedRows) {
        String recSuffix = autoLogging ? (" [REC:" + Math.max(0, recordedRows) + "]") : "";
        if (flightMode == FLIGHT_MODE_POSHOLD) {
            String motHex = String.format(Locale.US, "0x%02X", flowMotion & 0xff);
            return String.format(Locale.US,
                    "ToF:raw=%dmm st=%d ok=%d age=%d/%dms | Flow:%s sq=%d | M:%d/%d/%d/%d | 优化悬停:%s%s",
                    tofRawMm, tofRawStatus, tofOk, tofPollAgeMs, tofValidAgeMs,
                    motHex, flowSqual, m1, m2, m3, m4,
                    pdcaLearningEnabled ? "开启" : "固定",
                    recSuffix);
        }
        if (flightMode == FLIGHT_MODE_STABILIZE) {
            String rStr = Float.isNaN(roll) ? "--" : String.format(Locale.US, "%.1f", roll);
            String pStr = Float.isNaN(pitch) ? "--" : String.format(Locale.US, "%.1f", pitch);
            return String.format(Locale.US,
                    "模式:自稳手动 | 姿态R/P:%s°/%s° | M:%d/%d/%d/%d%s",
                    rStr, pStr, m1, m2, m3, m4, recSuffix);
        }
        int effCfg = (resolvedAltSensorCfg >= 1 && resolvedAltSensorCfg <= 3)
                ? resolvedAltSensorCfg : altSensorCfg;
        String zStr = Float.isNaN(estZ) ? "--" : String.format(Locale.US, "%.2f", estZ);
        String vzStr = Float.isNaN(estVz) ? "--" : String.format(Locale.US, "%.2f", estVz);
        String rStr = Float.isNaN(roll) ? "--" : String.format(Locale.US, "%.1f", roll);
        String pStr = Float.isNaN(pitch) ? "--" : String.format(Locale.US, "%.1f", pitch);
        String tofPart = (effCfg == 2 || effCfg == 3)
                ? String.format(Locale.US, " | ToF:%dmm(st=%d ok=%d)", tofRawMm, tofRawStatus, tofOk)
                : "";
        return String.format(Locale.US,
                "传感器:%s | Z:%sm Vz:%sm/s%s | 姿态R/P:%s°/%s° | M:%d/%d/%d/%d%s",
                altSensorFullTag(effCfg), zStr, vzStr, tofPart, rStr, pStr, m1, m2, m3, m4, recSuffix);
    }

    public static PosHoldTelemetry parseWsBinary(byte[] bytes, int length) {
        if (bytes == null || length != WS_POSHOLD_TELEM_SIZE) return null;
        ByteBuffer view = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN);
        if (view.getInt(0) != WS_POSHOLD_TELEM_MAGIC) return null;

        PosHoldTelemetry t = new PosHoldTelemetry();
        t.uptimeMs = view.getInt(4) & 0xffffffffL;
        t.flightMode = view.get(8) & 0xff;
        t.posholdPhase = view.get(9) & 0xff;
        t.posholdReason = view.get(10) & 0xff;
        t.ridState = view.get(11) & 0xff;
        int altHoldByte = view.get(12) & 0xff;
        t.altitudeHolding = (altHoldByte == 1);
        t.armedIdleMs = (altHoldByte >= 101) ? (altHoldByte - 100) * 100 : 0;
        t.tofRawStatus = view.get(13) & 0xff;
        t.tofOk = view.get(14) & 0xff;
        t.flowMotion = view.get(15) & 0xff;
        t.altSensorCfg = (t.flightMode == FLIGHT_MODE_ALTHOLD
                && t.flowMotion >= 1 && t.flowMotion <= 3) ? t.flowMotion : 0;
        t.flowSqual = view.get(16) & 0xff;
        t.cmdAck = view.get(17) & 0xff;
        t.m1 = view.getShort(18) & 0xffff;
        t.m2 = view.getShort(20) & 0xffff;
        t.m3 = view.getShort(22) & 0xffff;
        t.m4 = view.getShort(24) & 0xffff;
        t.tofMm = view.getShort(26) & 0xffff;
        t.tofRawMm = view.getShort(28);
        t.tofPollAgeMs = view.getShort(30) & 0xffff;
        t.tofValidAgeMs = view.getShort(32) & 0xffff;
        t.tofEkfAgeMs = view.getShort(34) & 0xffff;
        t.flowShutter = view.getShort(36) & 0xffff;
        t.flowDx = view.getShort(38);
        t.flowDy = view.getShort(40);
        t.flowPollAgeMs = view.getShort(42) & 0xffff;
        t.flowMotionAgeMs = view.getShort(44) & 0xffff;
        t.linkAgeMs = view.getShort(46) & 0xffff;
        t.battery = view.getFloat(48);
        t.relativeHeight = view.getFloat(52);
        t.posholdTargetX = view.getFloat(56);
        t.posholdTargetY = view.getFloat(60);
        t.posholdTargetZ = view.getFloat(64);
        t.estX = view.getFloat(68);
        t.estY = view.getFloat(72);
        t.estZ = view.getFloat(76);
        t.estVx = view.getFloat(80);
        t.estVy = view.getFloat(84);
        t.estVz = view.getFloat(88);
        t.roll = view.getFloat(92);
        t.pitch = view.getFloat(96);
        t.yaw = view.getFloat(100);
        t.cmdThrust = view.getFloat(104);
        t.cmdRoll = view.getFloat(108);
        t.cmdPitch = view.getFloat(112);
        t.cmdYaw = view.getFloat(116);
        return t;
    }

    public static PosHoldTelemetry parseTelemetryJson(String jsonText) {
        if (jsonText == null || jsonText.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(jsonText);
            PosHoldTelemetry t = new PosHoldTelemetry();
            t.uptimeMs = o.optLong("uptimeMs", 0L);
            t.flightMode = o.optInt("flightMode", 0);
            t.altSensorCfg = o.optInt("altSensorCfg", 0);
            t.posholdPhase = o.optInt("posholdPhase", 0);
            t.posholdReason = o.optInt("posholdReason", 0);
            t.ridState = o.optInt("ridState", 0);
            t.altitudeHolding = o.optBoolean("altitudeHolding", false);
            t.armedIdleMs = o.optInt("armedIdleMs", 0);
            t.tofRawStatus = o.optInt("tofRawStatus", 0);
            t.tofOk = o.optInt("tofOk", 0);
            t.flowMotion = o.optInt("flowMotion", 0);
            if (t.altSensorCfg == 0 && t.flightMode == FLIGHT_MODE_ALTHOLD
                    && t.flowMotion >= 1 && t.flowMotion <= 3) {
                t.altSensorCfg = t.flowMotion;
            }
            t.flowSqual = o.optInt("flowSqual", 0);
            t.cmdAck = 0;
            t.m1 = o.optInt("m1", 0);
            t.m2 = o.optInt("m2", 0);
            t.m3 = o.optInt("m3", 0);
            t.m4 = o.optInt("m4", 0);
            t.tofMm = o.optInt("tofMm", 0);
            t.tofRawMm = o.optInt("tofRawMm", 0);
            t.tofPollAgeMs = o.optInt("tofPollAgeMs", 0);
            t.tofValidAgeMs = o.optInt("tofValidAgeMs", 0);
            t.tofEkfAgeMs = o.optInt("tofEkfAgeMs", 0);
            t.flowShutter = o.optInt("flowShutter", 0);
            t.flowDx = o.optInt("flowDx", 0);
            t.flowDy = o.optInt("flowDy", 0);
            t.flowPollAgeMs = o.optInt("flowPollAgeMs", 0);
            t.flowMotionAgeMs = o.optInt("flowMotionAgeMs", 0);
            t.linkAgeMs = o.optInt("linkAgeMs", 0);
            t.battery = (float) o.optDouble("battery", 0.0);
            t.relativeHeight = (float) o.optDouble("relativeHeight", 0.0);
            t.posholdTargetX = (float) o.optDouble("posholdTargetX", 0.0);
            t.posholdTargetY = (float) o.optDouble("posholdTargetY", 0.0);
            t.posholdTargetZ = (float) o.optDouble("posholdTargetZ", 0.0);
            t.estX = (float) o.optDouble("estX", 0.0);
            t.estY = (float) o.optDouble("estY", 0.0);
            t.estZ = (float) o.optDouble("estZ", 0.0);
            t.estVx = (float) o.optDouble("estVx", 0.0);
            t.estVy = (float) o.optDouble("estVy", 0.0);
            t.estVz = (float) o.optDouble("estVz", 0.0);
            t.roll = (float) o.optDouble("roll", 0.0);
            t.pitch = (float) o.optDouble("pitch", 0.0);
            t.yaw = (float) o.optDouble("yaw", 0.0);
            t.cmdThrust = (float) o.optDouble("cmdThrust", 0.0);
            t.cmdRoll = (float) o.optDouble("cmdRoll", 0.0);
            t.cmdPitch = (float) o.optDouble("cmdPitch", 0.0);
            t.cmdYaw = (float) o.optDouble("cmdYaw", 0.0);
            t.mcSeq = o.optInt("mcSeq", 0);
            t.mcState = o.optInt("mcState", 0);
            t.mcFlags = o.optInt("mcFlags", 0);
            JSONArray vibArr = o.optJSONArray("mcVib");
            if (vibArr != null) {
                for (int i = 0; i < 4 && i < vibArr.length(); i++) {
                    t.mcVib[i] = vibArr.optInt(i, 0);
                }
            }
            JSONArray sagArr = o.optJSONArray("mcSag");
            if (sagArr != null) {
                for (int i = 0; i < 4 && i < sagArr.length(); i++) {
                    t.mcSag[i] = sagArr.optInt(i, 0);
                }
            }
            return t;
        } catch (JSONException e) {
            return null;
        }
    }

    public boolean hasCompletedMotorCheck() {
        return mcState == 2 && mcSeq > 0;
    }

    public String formatMotorCheckSummary() {
        StringBuilder issues = new StringBuilder();
        boolean hasHardNoSpin = false;
        for (int i = 0; i < 4; i++) {
            int flag = (mcFlags >> (2 * i)) & 0x03;
            if (flag == 0) continue;
            if (issues.length() > 0) issues.append("；");
            if (flag == 3) {
                hasHardNoSpin = true;
                issues.append(MOTOR_POS_NAMES[i]).append("未转或卡滞(查插头/焊点/异物)");
            } else if (flag == 2) {
                issues.append(MOTOR_POS_NAMES[i])
                        .append("负载偏重(压降").append(mcSag[i]).append("mV，查桨底间隙/缠绕)");
            } else if (flag == 1) {
                issues.append(MOTOR_POS_NAMES[i])
                        .append("振动偏大(").append(mcVib[i]).append("mg，查胶圈/脚座锁扣/桨叶)");
            }
        }
        if (issues.length() == 0) {
            return String.format(Locale.US,
                    "体检正常：四电机良好 (振动 %d/%d/%d/%dmg)",
                    mcVib[0], mcVib[1], mcVib[2], mcVib[3]);
        }
        return (hasHardNoSpin ? "体检异常：" : "体检提示：") + issues;
    }

    /**
     * Pinpoints specific motor/propeller cause & adjustment steps when yaw torque asymmetry
     * or uncommanded nose rotation is detected in flight.
     * Layout: M1=右前(B桨,CCW), M2=右后(A桨,CW), M3=左后(B桨,CCW), M4=左前(A桨,CW).
     */
    public static String buildYawMotorAdvice(float cmdYaw,
                                             float cmdRoll,
                                             float cmdPitch,
                                             int mcFlags,
                                             boolean detailed) {
        boolean ccwSpin = cmdYaw > 0.0f;
        int m1Flag = mcFlags & 0x03;
        int m2Flag = (mcFlags >> 2) & 0x03;
        int m3Flag = (mcFlags >> 4) & 0x03;
        int m4Flag = (mcFlags >> 6) & 0x03;

        if (ccwSpin) {
            boolean m3Weak = (cmdRoll > 6500.0f && cmdPitch < -11500.0f) || (m3Flag != 0);
            boolean m1Weak = (cmdRoll < -1500.0f && cmdPitch > -3500.0f) || (m1Flag != 0);
            if (m3Weak) {
                return detailed
                        ? "机头逆时针偏转诊断：重点检查 左后M3(B桨) 桨距留2mm/轴缠杂物/底勿顶脚座，并将电机顺时针轻掰扶正垂直"
                        : "偏航提示：机头逆时针偏转，疑 左后M3(B桨) 阻力大或微歪，落地后查桨距(留2mm)并扶正";
            }
            if (m1Weak) {
                return detailed
                        ? "机头逆时针偏转诊断：重点检查 右前M1(B桨) 桨距留2mm/轴缠杂物/底勿顶脚座，并将电机顺时针轻掰扶正垂直"
                        : "偏航提示：机头逆时针偏转，疑 右前M1(B桨) 阻力大或微歪，落地后查桨距(留2mm)并扶正";
            }
            return detailed
                    ? "机头逆时针转向调整：①查 左后M3/右前M1(B桨) 桨距留2mm、底勿顶脚座；②四电机顺时针轻掰扶正垂直，或把 左前M4(A桨) 略微调高"
                    : "偏航提示：机头逆时针力矩偏大(右前M1/左后M3高负载)，落地后查看具体电机调整步骤";
        } else {
            boolean m2Weak = (cmdRoll < -1500.0f && cmdPitch < -11500.0f) || (m2Flag != 0);
            boolean m4Weak = (cmdRoll > 6500.0f && cmdPitch > -3500.0f) || (m4Flag != 0);
            if (m2Weak) {
                return detailed
                        ? "机头顺时针偏转诊断：重点检查 右后M2(A桨) 桨距留2mm/轴缠杂物/底勿顶脚座，并将电机逆时针轻掰扶正垂直"
                        : "偏航提示：机头顺时针偏转，疑 右后M2(A桨) 阻力大或微歪，落地后查桨距(留2mm)并扶正";
            }
            if (m4Weak) {
                return detailed
                        ? "机头顺时针偏转诊断：重点检查 左前M4(A桨) 桨距留2mm/轴缠杂物/底勿顶脚座，并将电机逆时针轻掰扶正垂直"
                        : "偏航提示：机头顺时针偏转，疑 左前M4(A桨) 阻力大或微歪，落地后查桨距(留2mm)并扶正";
            }
            return detailed
                    ? "机头顺时针转向调整：①查 右后M2/左前M4(A桨) 桨距留2mm、底勿顶脚座；②四电机逆时针轻掰扶正垂直，或把 右前M1(B桨) 略微调高"
                    : "偏航提示：机头顺时针力矩偏大(右后M2/左前M4高负载)，落地后查看具体电机调整步骤";
        }
    }
}
