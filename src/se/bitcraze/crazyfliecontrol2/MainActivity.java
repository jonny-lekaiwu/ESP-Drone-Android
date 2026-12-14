/**
 *    ||          ____  _ __
 * +------+      / __ )(_) /_______________ _____  ___
 * | 0xBC |     / __  / / __/ ___/ ___/ __ `/_  / / _ \
 * +------+    / /_/ / / /_/ /__/ /  / /_/ / / /_/  __/
 *  ||  ||    /_____/_/\__/\___/_/   \__,_/ /___/\___/
 *
 * Copyright (C) 2013 Bitcraze AB
 *
 * Crazyflie Nano Quadcopter Client
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 */

package se.bitcraze.crazyfliecontrol2;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;

import se.bitcraze.crazyflie.lib.crazyradio.Crazyradio;
import se.bitcraze.crazyfliecontrol.controller.AbstractController;
import se.bitcraze.crazyfliecontrol.controller.Controls;
import se.bitcraze.crazyfliecontrol.controller.GamepadController;
import se.bitcraze.crazyfliecontrol.controller.GyroscopeController;
import se.bitcraze.crazyfliecontrol.controller.IController;
import se.bitcraze.crazyfliecontrol.controller.TouchController;
import se.bitcraze.crazyfliecontrol.prefs.PreferencesActivity;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.SoundPool;
import android.media.SoundPool.OnLoadCompleteListener;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.provider.Settings;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.util.Log;
import android.util.TypedValue;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.MobileAnarchy.Android.Widgets.Joystick.JoystickView;
import com.tinydrone.android.R;

public class MainActivity extends EspActivity {

    private static final String LOG_TAG = "CrazyflieControl";
    private static final int MY_PERMISSIONS_REQUEST_LOCATION = 42;
    public static final String PREF_CAREFREE_MODE = "tinydrone_carefree_mode";
    public static final String PREF_YAW_LOCKED = "tinydrone_yaw_locked";
    public static final String PREF_MANUAL_PORTRAIT_MODE = "tinydrone_manual_portrait_mode";
    private static final String PREF_FLIGHT_MODE_DEFAULTS_V2 = "tinydrone_flight_mode_defaults_v2";
    private static final String PREF_WEB_SYNC_DEFAULTS_V3 = "tinydrone_web_sync_defaults_v3";

    // Synchronized with Web UI battery thresholds (<3.60V amber low, <3.40V critical red blink)
    private static final float LOW_BATTERY_AMBER_VOLTAGE = 3.60f;
    private static final float CRITICAL_BATTERY_VOLTAGE = 3.40f;
    private static final long LOW_BATTERY_BLINK_INTERVAL_MS = 1000L;

    private JoystickView mJoystickViewLeft;
    private JoystickView mJoystickViewRight;
    private FlightDataView mFlightDataView;
    private ImageButton mJoystickLeftHLock;
    private TextView mCarefreeModeToggle;
    private TextView mCameraFlipToggle;
    private TextView mOrientationToggle;
    private volatile boolean mCarefreeMode;

    // Assisted flight UI & state (synchronized 1-to-1 with web_remote.html)
    private LinearLayout mPosHoldLeftDock;
    private LinearLayout mPosHoldRightDock;
    private TextView mPhIdleBtn;
    private TextView mPhTakeoffBtn;
    private TextView mPhLandBtn;
    private TextView mPhEstopBtn;
    private TextView mPosHoldDiagView;
    private TextView mPosHoldStatusBanner;
    private ImageButton mSettingsButton;

    private DroneWebClient mDroneWebClient;
    private final PosHoldCsvLogger mPosHoldCsvLogger = new PosHoldCsvLogger();
    private final Handler mUiHandler = new Handler();

    private volatile boolean mUdpConnected;
    private volatile boolean mControlReady;
    private volatile int mCurrentFlightMode = PosHoldTelemetry.FLIGHT_MODE_STABILIZE;
    private volatile int mCurrentAltSensorCfg = 0;
    private volatile int mPosHoldPhase = PosHoldTelemetry.PHASE_GROUND;
    private volatile int mPosHoldReason = 0;
    private volatile int mPosHoldArmedIdleMs = 0;
    private volatile PosHoldTelemetry mLastPosHoldTelemetry;
    private volatile long mLastFullTelemetryAtMs = 0L;
    private boolean mPosHoldEstopArmed = false;

    private MainPresenter mPresenter;

    private final Runnable mClearEstopConfirmRunnable = this::clearPosHoldEstopConfirm;
    private final Runnable mTakeoffBlockedLogRunnable = () -> {
        if (mPosHoldCsvLogger.isAutoLogging()
                && !mPosHoldCsvLogger.isSavedCurrentSession()
                && !mPosHoldCsvLogger.hasSeenActiveFlight()
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
            finishAndNotifyAutoLog("takeoff_blocked");
        }
    };
    private final Runnable mTakeoffFastRetryRunnable = () -> {
        if (!mUdpConnected || !mControlReady || !PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            return;
        }
        if (mPosHoldCsvLogger.hasSeenActiveFlight() || mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND) {
            return;
        }
        if (PosHoldTelemetry.isHardTakeoffFault(mPosHoldReason)) {
            return;
        }
        mPosHoldCsvLogger.appendEventIfLogging(
                mLastPosHoldTelemetry, "auto_retry_takeoff",
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        if (mPresenter != null) mPresenter.sendNeutralAssistedSetpointNow();
        if (mDroneWebClient != null) {
            mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_TAKEOFF, null);
        }
        boolean autoLog = isAutoSaveLogEnabled();
        setStatusBannerText(autoLog
                ? ("首次起飞未就绪，已自动快速重试起飞 (" + mPosHoldCsvLogger.getSessionFilename() + ")")
                : "首次起飞未就绪，已自动快速重试起飞");
    };

    private ImageView mVideoView;
    private TextView mVideoStatusView;
    private UdpVideoReceiver mVideoReceiver;
    private final Object mVideoFrameLock = new Object();
    private Bitmap mPendingVideoFrame;
    private boolean mVideoFramePosted;
    private long mVideoFpsWindowStartMs;
    private int mVideoFpsFrameCount;

    private SharedPreferences mPreferences;

    private IController mController;
    private GamepadController mGamepadController;

    private String mRadioChannelDefaultValue;
    private String mRadioDatarateDefaultValue;

    private boolean mDoubleBackToExitPressedOnce = false;
    private Controls mControls;
    private SoundPool mSoundPool;
    private boolean mLoaded;
    private int mSoundConnect;
    private int mSoundDisconnect;

    private ImageButton mToggleConnectButton;
    private ImageButton mRingEffectButton;
    private ImageButton mHeadlightButton;
    private ImageButton mBuzzerSoundButton;
    private File mCacheDir;

    private ImageView mBatteryIcon;
    private TextView mTextView_battery;
    private TextView mTextView_linkQuality;
    private static final int SAVE_FLIGHT_DIAGNOSTICS = 83;
    private FlightDiagnostics flightDiagnostics;
    private File exportDiagnostics;
    private final Handler mBatteryWarningHandler = new Handler();
    private boolean mLowBatteryWarningActive;
    private boolean mBatteryWarningRed;
    private final Runnable mBatteryWarningRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mLowBatteryWarningActive || mBatteryIcon == null) return;
            mBatteryWarningRed = !mBatteryWarningRed;
            if (mBatteryWarningRed) {
                mBatteryIcon.setColorFilter(Color.RED);
            } else {
                mBatteryIcon.clearColorFilter();
            }
            mBatteryWarningHandler.postDelayed(this, LOW_BATTERY_BLINK_INTERVAL_MS);
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mPresenter = new MainPresenter(this);

        setDefaultPreferenceValues();
        migrateWebSyncDefaultsIfNeeded();

        mPreferences.edit()
                .putBoolean(PreferencesActivity.KEY_RUNTIME_ALTITUDE_HOLD_ACTIVE, false)
                .putBoolean(PREF_MANUAL_PORTRAIT_MODE, false)
                .apply();

        mBatteryIcon = (ImageView) findViewById(R.id.battery_icon);
        mTextView_battery = (TextView) findViewById(R.id.battery_text);
        mTextView_linkQuality = (TextView) findViewById(R.id.linkQuality_text);

        setBatteryLevel(-1.0f);
        setLinkQualityText("N/A");

        mControls = new Controls(this, mPreferences);
        mControls.setDefaultPreferenceValues(getResources());

        mJoystickViewLeft = (JoystickView) findViewById(R.id.joystick_left);
        mJoystickViewRight = (JoystickView) findViewById(R.id.joystick_right);
        mJoystickViewRight.setLeft(false);
        mController = new TouchController(mControls, this, mJoystickViewLeft, mJoystickViewRight);
        mJoystickLeftHLock = findViewById(R.id.joystick_left_hlock);
        mJoystickLeftHLock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean targetState = !mJoystickViewLeft.isHorizontalLocked();
                applyFlightModeState(false, targetState);
            }
        });
        mCarefreeModeToggle = (TextView) findViewById(R.id.carefree_mode_toggle);
        if (!mPreferences.getBoolean(PREF_FLIGHT_MODE_DEFAULTS_V2, false)) {
            mPreferences.edit()
                    .putBoolean(PREF_CAREFREE_MODE, false)
                    .putBoolean(PREF_YAW_LOCKED, true)
                    .putBoolean(PREF_FLIGHT_MODE_DEFAULTS_V2, true)
                    .apply();
        }
        mCarefreeMode = mPreferences.getBoolean(PREF_CAREFREE_MODE, false);
        mCarefreeModeToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    return;
                }
                applyFlightModeState(!mCarefreeMode, false);
            }
        });
        applyFlightModeState(mCarefreeMode,
                !mCarefreeMode && mPreferences.getBoolean(PREF_YAW_LOCKED, true));

        mCameraFlipToggle = (TextView) findViewById(R.id.camera_flip_toggle);
        mCameraFlipToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean enabled = !mPreferences.getBoolean(
                        PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false);
                mPreferences.edit()
                        .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, enabled)
                        .apply();
                applyCameraFlipState();
            }
        });

        mOrientationToggle = (TextView) findViewById(R.id.orientation_toggle);
        if (mOrientationToggle != null) {
            mOrientationToggle.setOnClickListener(v -> toggleManualOrientation());
        }

        mGamepadController = new GamepadController(mControls, this, mPreferences);
        mGamepadController.setDefaultPreferenceValues(getResources());

        mToggleConnectButton = (ImageButton) findViewById(R.id.imageButton_connect);
        mSettingsButton = (ImageButton) findViewById(R.id.imageButton_settings);
        initializeMenuButtons();
        initializeAssistedFlightControls();

        mFlightDataView = (FlightDataView) findViewById(R.id.flightdataview);
        mFlightDataView.attachStatusViews(
                (TextView) findViewById(R.id.rid_operation_status),
                (TextView) findViewById(R.id.altitude_hold_status));

        mVideoView = (ImageView) findViewById(R.id.video_view);
        mVideoStatusView = (TextView) findViewById(R.id.video_status);
        applyCameraFlipState();
        ensureVideoReceiver();

        mRingEffectButton = (ImageButton) findViewById(R.id.button_ledRing);
        mHeadlightButton = (ImageButton) findViewById(R.id.button_headLight);
        mBuzzerSoundButton = (ImageButton) findViewById(R.id.button_buzzerSound);

        mDroneWebClient = new DroneWebClient(this, new DroneWebClient.Listener() {
            @Override
            public void onTelemetry(final PosHoldTelemetry telemetry) {
                runOnUiThread(() -> handleFullPosHoldTelemetry(telemetry));
            }

            @Override
            public void onFeatures(final PosHoldTelemetry.FeaturesInfo features) {
                runOnUiThread(() -> handleDroneFeatures(features));
            }

            @Override
            public void onWsStateChanged(final boolean connected) {
                runOnUiThread(() -> syncPosHoldButtons());
            }
        });

        IntentFilter filter = new IntentFilter();
        filter.addAction(this.getPackageName() + ".USB_PERMISSION");
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        registerReceiver(mUsbReceiver, filter);

        initializeSounds();
        setCacheDir();
        applyOrientationLayoutRules(getResources().getConfiguration().orientation);
        syncPosHoldButtons();
    }

    private void migrateWebSyncDefaultsIfNeeded() {
        if (mPreferences.getBoolean(PREF_WEB_SYNC_DEFAULTS_V3, false)) {
            return;
        }
        SharedPreferences.Editor ed = mPreferences.edit();
        // Synchronize camera flip H & V defaults to true (matching Web UI so tapping 翻转 flips 180° immediately)
        if (!mPreferences.getBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false)) {
            ed.putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, true);
            ed.putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, true);
        }
        if (!mPreferences.contains(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG)) {
            ed.putBoolean(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG, true);
        }
        if (!mPreferences.contains(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG)) {
            ed.putBoolean(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG, true);
        }
        if (!mPreferences.contains(PreferencesActivity.KEY_PREF_PDCA_LEARNING)) {
            ed.putBoolean(PreferencesActivity.KEY_PREF_PDCA_LEARNING, false);
        }
        // Migrate any legacy normalized [-0.5..0.5] trim value to degrees [-5.0..5.0]
        migrateSingleTrimKey(ed, PreferencesActivity.KEY_PREF_ROLLTRIM);
        migrateSingleTrimKey(ed, PreferencesActivity.KEY_PREF_PITCHTRIM);
        ed.putBoolean(PREF_WEB_SYNC_DEFAULTS_V3, true);
        ed.apply();
    }

    private void migrateSingleTrimKey(SharedPreferences.Editor ed, String key) {
        String raw = mPreferences.getString(key, "0.0");
        try {
            float v = Float.parseFloat(raw);
            if (Math.abs(v) > 0.0f && Math.abs(v) <= 0.5f) {
                float deg = Controls.clampTrimDeg(v * 15.0f);
                ed.putString(key, String.format(Locale.US, "%.1f", deg));
            }
        } catch (Exception ignored) {
            ed.putString(key, "0.0");
        }
    }

    private void initializeAssistedFlightControls() {
        mPosHoldLeftDock = (LinearLayout) findViewById(R.id.poshold_left_dock);
        mPosHoldRightDock = (LinearLayout) findViewById(R.id.poshold_right_dock);
        mPhIdleBtn = (TextView) findViewById(R.id.ph_idle_btn);
        mPhTakeoffBtn = (TextView) findViewById(R.id.ph_takeoff_btn);
        mPhLandBtn = (TextView) findViewById(R.id.ph_land_btn);
        mPhEstopBtn = (TextView) findViewById(R.id.ph_estop_btn);
        mPosHoldDiagView = (TextView) findViewById(R.id.poshold_diag);
        mPosHoldStatusBanner = (TextView) findViewById(R.id.poshold_status_banner);

        if (mPhIdleBtn != null) {
            mPhIdleBtn.setOnClickListener(v -> onPhIdleClicked());
        }
        if (mPhTakeoffBtn != null) {
            mPhTakeoffBtn.setOnClickListener(v -> onPhTakeoffClicked());
        }
        if (mPhLandBtn != null) {
            mPhLandBtn.setOnClickListener(v -> onPhLandClicked());
        }
        if (mPhEstopBtn != null) {
            mPhEstopBtn.setOnClickListener(v -> onPhEstopClicked());
        }
    }

    private boolean isAutoSaveLogEnabled() {
        return mPreferences.getBoolean(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG, true);
    }

    private boolean isShowDetailDiagEnabled() {
        return mPreferences.getBoolean(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG, true);
    }

    private boolean isPdcaLearningEnabled() {
        return mPreferences.getBoolean(PreferencesActivity.KEY_PREF_PDCA_LEARNING, false);
    }

    private int getCurrentStickThrust() {
        if (mController instanceof AbstractController) {
            return PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                    ? ((AbstractController) mController).getAssistedThrustAbsolute()
                    : Math.round(mController.getThrustAbsolute());
        }
        return PosHoldTelemetry.ALT_HOLD_CENTER;
    }

    private float getCurrentRawStickRoll() {
        if (mController instanceof AbstractController) {
            return ((AbstractController) mController).getRawStickRollDeg();
        }
        return 0.0f;
    }

    private float getCurrentRawStickPitch() {
        if (mController instanceof AbstractController) {
            return ((AbstractController) mController).getRawStickPitchDeg();
        }
        return 0.0f;
    }

    private float getCurrentStickYaw() {
        return mController != null ? mController.getYaw() : 0.0f;
    }

    private void centerAssistedSticksImmediate() {
        if (mController instanceof TouchController) {
            ((TouchController) mController).centerSticksImmediate();
        } else if (mControls != null) {
            mControls.resetAxisValues();
            updateFlightData();
        }
        if (mPresenter != null) {
            mPresenter.sendNeutralAssistedSetpointNow();
        }
    }

    private void onPhIdleClicked() {
        if (!mUdpConnected || !mControlReady || !PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            return;
        }
        if (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND) return;
        clearPosHoldEstopConfirm();
        boolean wasIdle = mPosHoldArmedIdleMs > 0;
        centerAssistedSticksImmediate();
        mPosHoldCsvLogger.appendEventIfLogging(
                mLastPosHoldTelemetry, wasIdle ? "cmd_idle_stop" : "cmd_arm_idle",
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        setStatusBannerText(wasIdle
                ? "已发送停桨指令"
                : "已开启5秒限时怠速测桨：可随时点一键起飞或再次点击停桨");
        if (mDroneWebClient != null) {
            mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_ARM_IDLE,
                    () -> runOnUiThread(() -> setStatusBannerText("解锁怠速指令发送失败")));
        }
    }

    private void onPhTakeoffClicked() {
        if (!mUdpConnected || !mControlReady || !PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            return;
        }
        if (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND) return;
        clearPosHoldEstopConfirm();
        mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
        mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);

        centerAssistedSticksImmediate();
        boolean autoSave = isAutoSaveLogEnabled();
        if (autoSave) {
            String filename = mPosHoldCsvLogger.startAutoTakeoffSession(
                    this, mLastPosHoldTelemetry,
                    PosHoldTelemetry.ALT_HOLD_CENTER, 0.0f, 0.0f, 0.0f);
            if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(true);
            mUiHandler.postDelayed(mTakeoffBlockedLogRunnable, 2300L);
            setStatusBannerText("已起飞指令，落地后自动保存 " + filename);
        } else {
            mPosHoldCsvLogger.resetSessionFlags();
            if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(false);
            setStatusBannerText("已发送一键起飞指令");
        }
        if (mPhLandBtn != null) mPhLandBtn.setEnabled(true);
        if (mDroneWebClient != null) {
            mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_TAKEOFF,
                    () -> runOnUiThread(() -> setStatusBannerText("一键起飞发送失败")));
        }
        // Fast 320 ms automatic retry matching web_remote.html
        mUiHandler.postDelayed(mTakeoffFastRetryRunnable, 320L);
    }

    private void onPhLandClicked() {
        if (!mUdpConnected || !PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            return;
        }
        if (mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP) return;
        mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
        clearPosHoldEstopConfirm();
        mPosHoldCsvLogger.appendEventIfLogging(
                mLastPosHoldTelemetry, "cmd_land",
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        centerAssistedSticksImmediate();
        setStatusBannerText(isAutoSaveLogEnabled()
                ? "已发送一键降落指令，平稳降落确认后自动停桨并保存日志"
                : "已发送一键降落指令，平稳降落确认后将自动停桨");
        if (mDroneWebClient != null) {
            mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_LAND,
                    () -> runOnUiThread(() -> setStatusBannerText("一键降落发送失败")));
        }
    }

    private void onPhEstopClicked() {
        if (!mUdpConnected || !PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            return;
        }
        mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
        if (mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP) {
            clearPosHoldEstopConfirm();
            setStatusBannerText("已解除急停，当前处于地面待命");
            if (mDroneWebClient != null) {
                mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_CLEAR_ESTOP, null);
            }
            return;
        }
        double curHeightM = mLastPosHoldTelemetry != null
                ? mLastPosHoldTelemetry.currentEstimatedHeightM() : 0.0;
        if (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND
                || mPosHoldPhase == PosHoldTelemetry.PHASE_SPINUP
                || curHeightM < 0.25) {
            triggerImmediateEstop();
            return;
        }
        if (!mPosHoldEstopArmed) {
            mPosHoldEstopArmed = true;
            if (mPhEstopBtn != null) {
                mPhEstopBtn.setBackgroundResource(R.drawable.poshold_btn_estop_armed);
                mPhEstopBtn.setTextColor(Color.WHITE);
                mPhEstopBtn.setText(R.string.poshold_btn_estop_confirm);
            }
            setStatusBannerText("警告：空中急停将立即停桨并导致坠落！2.5秒内再点确认");
            mUiHandler.removeCallbacks(mClearEstopConfirmRunnable);
            mUiHandler.postDelayed(mClearEstopConfirmRunnable, 2500L);
            return;
        }
        triggerImmediateEstop();
    }

    private void triggerImmediateEstop() {
        clearPosHoldEstopConfirm();
        mPosHoldCsvLogger.appendEventIfLogging(
                mLastPosHoldTelemetry, "cmd_estop",
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        centerAssistedSticksImmediate();
        if (mDroneWebClient != null) {
            mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_ESTOP, null);
        }
        setStatusBannerText("急停已触发：已立即停桨");
    }

    private void clearPosHoldEstopConfirm() {
        mUiHandler.removeCallbacks(mClearEstopConfirmRunnable);
        mPosHoldEstopArmed = false;
        if (mPhEstopBtn != null) {
            mPhEstopBtn.setBackgroundResource(R.drawable.poshold_btn_estop);
            mPhEstopBtn.setTextColor(Color.parseColor("#FFB3B3"));
            mPhEstopBtn.setText(mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP
                    ? R.string.poshold_btn_estop_clear : R.string.poshold_btn_estop);
        }
    }

    private void syncPdcaLearningToDrone() {
        if (mCurrentFlightMode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD || mDroneWebClient == null) {
            return;
        }
        int cmd = isPdcaLearningEnabled()
                ? PosHoldTelemetry.CMD_PDCA_LEARN_ON
                : PosHoldTelemetry.CMD_PDCA_LEARN_OFF;
        mDroneWebClient.sendPosHoldCommandAsync(cmd, null);
    }

    private void finishAndNotifyAutoLog(String finalEvent) {
        mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
        mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
        if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(false);
        String savedName = mPosHoldCsvLogger.finishAndSave(
                this, mLastPosHoldTelemetry, finalEvent,
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        if (savedName != null) {
            setStatusBannerText("日志已自动保存到下载目录(Downloads)：" + savedName);
        }
    }

    private void setStatusBannerText(String text) {
        if (mPosHoldStatusBanner == null) return;
        if (text == null || text.isEmpty()) {
            mPosHoldStatusBanner.setVisibility(View.GONE);
            return;
        }
        mPosHoldStatusBanner.setText(text);
        mPosHoldStatusBanner.setVisibility(View.VISIBLE);
    }

    private void handleDroneFeatures(PosHoldTelemetry.FeaturesInfo features) {
        if (features == null) return;
        SharedPreferences.Editor ed = mPreferences.edit();
        if (features.version != null && !features.version.isEmpty()) {
            ed.putString(PreferencesActivity.KEY_RUNTIME_FIRMWARE_VERSION, features.version);
        }
        if (features.altSensorCfg >= 1 && features.altSensorCfg <= 3) {
            mCurrentAltSensorCfg = features.altSensorCfg;
        }
        if (features.flightMode >= 0 && (!mUdpConnected || mLastFullTelemetryAtMs == 0L)) {
            ed.putInt(PreferencesActivity.KEY_RUNTIME_FLIGHT_MODE, features.flightMode);
            applyDetectedFlightMode(features.flightMode);
            if (!mUdpConnected && PosHoldTelemetry.isAssistedMode(features.flightMode)) {
                if (features.flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    setStatusBannerText("定点模式已就绪：点击右上角连接后可解锁怠速或一键起飞");
                } else {
                    setStatusBannerText("定高模式("
                            + PosHoldTelemetry.altSensorFullTag(mCurrentAltSensorCfg)
                            + ")已就绪：点击右上角连接后可解锁怠速或一键起飞");
                }
            }
        }
        ed.apply();
    }

    private void applyDetectedFlightMode(int newMode) {
        int prevMode = mCurrentFlightMode;
        mCurrentFlightMode = newMode;
        if (mPresenter != null) {
            mPresenter.updateRuntimeFlightMode(newMode);
        }
        if (mControls != null) {
            mControls.setRuntimeFlightState(newMode, mPosHoldPhase);
        }
        if (mDroneWebClient != null) {
            mDroneWebClient.setKnownFlightMode(newMode);
        }
        boolean assisted = PosHoldTelemetry.isAssistedMode(newMode);
        configureAltitudeHoldControl(assisted);
        if (mController instanceof TouchController) {
            ((TouchController) mController).setOuterRingPalmRejection(
                    newMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
        }
        if (newMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD && mCarefreeMode) {
            setCarefreeMode(false);
        }
        if (prevMode != newMode) {
            mPreferences.edit()
                    .putInt(PreferencesActivity.KEY_RUNTIME_FLIGHT_MODE, newMode)
                    .apply();
            if (assisted && mUdpConnected) {
                centerAssistedSticksImmediate();
                if (newMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    syncPdcaLearningToDrone();
                    setStatusBannerText("定点待命：请人工检查桨叶与电机后点击一键起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                } else {
                    setStatusBannerText("定高待命("
                            + PosHoldTelemetry.altSensorFullTag(mCurrentAltSensorCfg)
                            + ")：可点解锁怠速测桨，或直接点击一键起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                }
            }
        }
        syncPosHoldButtons();
    }

    private void handleFullPosHoldTelemetry(PosHoldTelemetry data) {
        if (data == null) return;
        mLastFullTelemetryAtMs = SystemClock.elapsedRealtime();
        mLastPosHoldTelemetry = data;

        if (data.battery > 0.0f && data.battery <= 10.0f) {
            setBatteryLevel(data.battery);
        }
        if (mFlightDataView != null) {
            mFlightDataView.updateRelativeHeight(data.relativeHeight);
            mFlightDataView.setRidOperationState(data.ridState);
        }

        if (data.altSensorCfg >= 1 && data.altSensorCfg <= 3) {
            mCurrentAltSensorCfg = data.altSensorCfg;
        }
        int prevPhase = mPosHoldPhase;
        int prevIdleMs = mPosHoldArmedIdleMs;
        mPosHoldPhase = data.posholdPhase;
        mPosHoldReason = data.posholdReason;
        mPosHoldArmedIdleMs = (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND)
                ? Math.max(0, data.armedIdleMs) : 0;

        applyDetectedFlightMode(data.flightMode);
        if (mControls != null) {
            mControls.setRuntimeFlightState(mCurrentFlightMode, mPosHoldPhase);
        }

        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        if (!assisted) {
            if (mFlightDataView != null) mFlightDataView.setAltitudeHoldState(-1);
            syncPosHoldButtons();
            return;
        }

        int curThr = getCurrentStickThrust();
        if (mFlightDataView != null) {
            mFlightDataView.setAltitudeHoldCustomText(
                    data.formatAltitudeBadge(mCurrentAltSensorCfg, curThr));
        }

        if (mPosHoldCsvLogger.isAutoLogging()) {
            if (mPosHoldPhase >= PosHoldTelemetry.PHASE_SPINUP
                    && mPosHoldPhase <= PosHoldTelemetry.PHASE_LANDING) {
                mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
            }
            String saved = mPosHoldCsvLogger.onTelemetrySample(
                    this, data, curThr,
                    getCurrentRawStickRoll(), getCurrentRawStickPitch(), getCurrentStickYaw());
            if (saved != null) {
                mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
                mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
                if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(false);
                setStatusBannerText("日志已自动保存到下载目录(Downloads)：" + saved);
            }
        }

        if (mPosHoldDiagView != null) {
            mPosHoldDiagView.setText(data.formatDetailDiag(
                    mCurrentAltSensorCfg,
                    isPdcaLearningEnabled(),
                    mPosHoldCsvLogger.isAutoLogging(),
                    mPosHoldCsvLogger.getRecordedRowCount()));
        }

        syncPosHoldButtons();

        String reasonText = PosHoldTelemetry.reasonLabel(mPosHoldReason);
        boolean isPosHold = (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
        String shortName = isPosHold ? "定点" : "定高";

        if (prevIdleMs > 0 && mPosHoldArmedIdleMs == 0
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && reasonText.isEmpty()) {
            setStatusBannerText("解锁怠速已停桨，当前处于" + shortName + "待命");
        }
        if (!mPosHoldEstopArmed && (!mPosHoldCsvLogger.isSavedCurrentSession()
                || prevPhase != mPosHoldPhase
                || (!isPosHold && mPosHoldReason == 17))) {
            if (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && !reasonText.isEmpty()) {
                if (mPosHoldReason != 12 || prevPhase != PosHoldTelemetry.PHASE_GROUND) {
                    setStatusBannerText(mPosHoldReason == 12
                            ? reasonText : (shortName + "阻断：" + reasonText));
                }
            } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP) {
                setStatusBannerText("急停已锁定：请确认安全后点击解除急停");
            } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_HOVER) {
                if (!isPosHold && mPosHoldReason == 17) {
                    setStatusBannerText(reasonText);
                } else {
                    setStatusBannerText(isPosHold
                            ? "定点悬停中：左杆松手定高，右杆松手锁位，可随时点一键降落"
                            : "定高悬停中：左杆松手定高，右杆控姿态与方向，可随时点一键降落");
                }
            } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_LANDING) {
                setStatusBannerText(isAutoSaveLogEnabled()
                        ? "正在平稳垂直降落：确认落地后自动停桨并保存日志"
                        : "正在平稳垂直降落：确认落地后将自动停桨");
            }
        }
        updateFlightData();
    }

    public void onLegacyUdpFlightTelemetry(final int flightMode, final int ridOperationState) {
        runOnUiThread(() -> {
            setRidOperationState(ridOperationState);
            // If full WS/HTTP telemetry is fresh (<1.2s), let it drive detailed phase UI;
            // otherwise update mode & fallback badge immediately from the UDP packet.
            long age = SystemClock.elapsedRealtime() - mLastFullTelemetryAtMs;
            if (mLastFullTelemetryAtMs == 0L || age > 1200L) {
                applyDetectedFlightMode(flightMode);
                if (PosHoldTelemetry.isAssistedMode(flightMode) && mFlightDataView != null) {
                    String prefix = (flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD)
                            ? "定点" : ("定高(" + PosHoldTelemetry.altSensorShortTag(mCurrentAltSensorCfg) + ")");
                    String phaseStr = (ridOperationState == 0x02) ? "悬停中" : "待命";
                    mFlightDataView.setAltitudeHoldCustomText(prefix + "-" + phaseStr);
                }
            }
        });
    }

    public void onUdpLinkConnected(final boolean connected) {
        runOnUiThread(() -> {
            if (mUdpConnected == connected) return;
            mUdpConnected = connected;
            if (connected) {
                mControlReady = true;
                mLastFullTelemetryAtMs = 0L;
                if (mDroneWebClient != null) {
                    mDroneWebClient.setKnownFlightMode(mCurrentFlightMode);
                    mDroneWebClient.start();
                }
                if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    syncPdcaLearningToDrone();
                    setStatusBannerText("定点就绪：请人工检查桨叶与电机后点一键起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                } else if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_ALTHOLD) {
                    setStatusBannerText("定高就绪("
                            + PosHoldTelemetry.altSensorFullTag(mCurrentAltSensorCfg)
                            + ")：可点解锁怠速测桨，或点一键起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                } else {
                    setStatusBannerText(null);
                }
            } else {
                mControlReady = false;
                if (mPosHoldCsvLogger.isAutoLogging() && !mPosHoldCsvLogger.isSavedCurrentSession()
                        && mPosHoldCsvLogger.getRecordedRowCount() > 0) {
                    finishAndNotifyAutoLog("auto_save_disconnect");
                }
                mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
                mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
                if (mDroneWebClient != null) {
                    mDroneWebClient.setFastLoggingPoll(false);
                    mDroneWebClient.stop();
                }
                mPosHoldPhase = PosHoldTelemetry.PHASE_GROUND;
                mPosHoldArmedIdleMs = 0;
                clearPosHoldEstopConfirm();
                if (!mPosHoldCsvLogger.isSavedCurrentSession()) {
                    setStatusBannerText(null);
                }
            }
            syncPosHoldButtons();
        });
    }

    public void onControlLinkReady() {
        runOnUiThread(() -> {
            mControlReady = true;
            if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                syncPdcaLearningToDrone();
            }
            syncPosHoldButtons();
        });
    }

    public void onConnectionReset() {
        runOnUiThread(() -> {
            mControlReady = false;
            mPosHoldPhase = PosHoldTelemetry.PHASE_GROUND;
            mPosHoldArmedIdleMs = 0;
            clearPosHoldEstopConfirm();
            if (mFlightDataView != null) {
                mFlightDataView.setAltitudeHoldState(-1);
                mFlightDataView.setRidOperationState(0x00);
                mFlightDataView.updateRelativeHeight(Float.NaN);
            }
            syncPosHoldButtons();
        });
    }

    private void syncPosHoldButtons() {
        boolean isPosHold = (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
        boolean isAssisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        boolean idleActive = isAssisted
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND
                && mPosHoldArmedIdleMs > 0;

        if (mPosHoldLeftDock != null) {
            mPosHoldLeftDock.setVisibility(isAssisted ? View.VISIBLE : View.GONE);
        }
        if (mPosHoldRightDock != null) {
            mPosHoldRightDock.setVisibility(isAssisted ? View.VISIBLE : View.GONE);
        }
        if (mPosHoldDiagView != null) {
            boolean showDiag = isAssisted && mUdpConnected && isShowDetailDiagEnabled();
            mPosHoldDiagView.setVisibility(showDiag ? View.VISIBLE : View.GONE);
        }

        if (mSettingsButton != null) {
            boolean lockSettings = mUdpConnected && isAssisted
                    && (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND || idleActive);
            mSettingsButton.setEnabled(!lockSettings);
            mSettingsButton.setAlpha(lockSettings ? 0.38f : 1.0f);
        }

        if (mCarefreeModeToggle != null) {
            if (isPosHold) {
                if (mCarefreeMode) setCarefreeMode(false);
                mCarefreeModeToggle.setEnabled(false);
                mCarefreeModeToggle.setAlpha(0.38f);
            } else {
                mCarefreeModeToggle.setEnabled(true);
                mCarefreeModeToggle.setAlpha(1.0f);
            }
        }

        if (!isAssisted) return;

        boolean ready = mUdpConnected && mControlReady;
        if (mPhIdleBtn != null) {
            boolean en = ready && (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND);
            mPhIdleBtn.setEnabled(en);
            mPhIdleBtn.setAlpha(en ? 1.0f : 0.38f);
            if (idleActive) {
                int remainSec = Math.max(1, Math.min(5, (int) Math.ceil(mPosHoldArmedIdleMs / 1000.0)));
                mPhIdleBtn.setText("停桨(" + remainSec + "s)");
                mPhIdleBtn.setBackgroundResource(R.drawable.poshold_btn_idle_active);
                mPhIdleBtn.setTextColor(Color.WHITE);
            } else {
                mPhIdleBtn.setText(R.string.poshold_btn_idle);
                mPhIdleBtn.setBackgroundResource(R.drawable.poshold_btn_idle);
                mPhIdleBtn.setTextColor(Color.parseColor("#FFD97D"));
            }
        }
        if (mPhTakeoffBtn != null) {
            boolean en = ready && (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND);
            mPhTakeoffBtn.setEnabled(en);
            mPhTakeoffBtn.setAlpha(en ? 1.0f : 0.38f);
        }
        if (mPhLandBtn != null) {
            boolean en = ready && (mPosHoldPhase != PosHoldTelemetry.PHASE_ESTOP);
            mPhLandBtn.setEnabled(en);
            mPhLandBtn.setAlpha(en ? 1.0f : 0.38f);
        }
        if (mPhEstopBtn != null) {
            mPhEstopBtn.setEnabled(ready);
            mPhEstopBtn.setAlpha(ready ? 1.0f : 0.38f);
            if (!mPosHoldEstopArmed) {
                mPhEstopBtn.setText(mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP
                        ? R.string.poshold_btn_estop_clear : R.string.poshold_btn_estop);
            }
        }
    }

    private void initializeSounds() {
        this.setVolumeControlStream(AudioManager.STREAM_MUSIC);
        mSoundPool = new SoundPool(10, AudioManager.STREAM_MUSIC, 0);
        mSoundPool.setOnLoadCompleteListener(new OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool soundPool, int sampleId, int status) {
                mLoaded = true;
            }
        });
        mSoundConnect = mSoundPool.load(this, R.raw.proxima, 1);
        mSoundDisconnect = mSoundPool.load(this, R.raw.tejat, 1);
    }

    private void setCacheDir() {
        if (isExternalStorageWriteable()) {
            if (mCacheDir == null) {
                File appDir = getApplicationContext().getExternalFilesDir(null);
                mCacheDir = new File(appDir, "TOC_cache");
                mCacheDir.mkdirs();
            }
        } else {
            mCacheDir = null;
        }
    }

    private boolean isExternalStorageWriteable() {
        String state = Environment.getExternalStorageState();
        return Environment.MEDIA_MOUNTED.equals(state);
    }

    private void setDefaultPreferenceValues() {
        PreferenceManager.setDefaultValues(this, R.xml.preferences, false);
        mPreferences = PreferenceManager.getDefaultSharedPreferences(this);

        mRadioChannelDefaultValue = getString(R.string.preferences_radio_channel_defaultValue);
        mRadioDatarateDefaultValue = getString(R.string.preferences_radio_datarate_defaultValue);
    }

    private void checkScreenLock() {
        boolean isScreenLock = mPreferences.getBoolean(
                PreferencesActivity.KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, true);
        boolean manualPortrait = mPreferences.getBoolean(PREF_MANUAL_PORTRAIT_MODE, false);
        if (manualPortrait) {
            setRequestedOrientation(isScreenLock
                    ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        } else if (isScreenLock) {
            int rotation = getWindowManager().getDefaultDisplay().getRotation();
            if (rotation == Surface.ROTATION_270) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            }
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
        syncOrientationButtonUi();
    }

    private void toggleManualOrientation() {
        boolean curPortrait = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_PORTRAIT;
        boolean nextPortrait = !curPortrait;
        mPreferences.edit().putBoolean(PREF_MANUAL_PORTRAIT_MODE, nextPortrait).apply();
        checkScreenLock();
    }

    private void syncOrientationButtonUi() {
        if (mOrientationToggle == null) return;
        boolean isPortrait = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_PORTRAIT;
        mOrientationToggle.setText(isPortrait
                ? R.string.orientation_landscape_short
                : R.string.orientation_portrait_short);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientationLayoutRules(newConfig.orientation);
        syncOrientationButtonUi();
    }

    private int dpToPx(int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics()));
    }

    /**
     * Dynamically adapts the joystick and dock positions between Landscape and Portrait
     * without recreating MainActivity, keeping the active UDP control & video link uninterrupted.
     */
    private void applyOrientationLayoutRules(int orientation) {
        if (mJoystickViewLeft == null || mJoystickViewRight == null || mVideoView == null) {
            return;
        }
        boolean portrait = (orientation == Configuration.ORIENTATION_PORTRAIT);
        int screenWidthPx = getResources().getDisplayMetrics().widthPixels;
        int halfWidthPx = Math.max(dpToPx(140), (screenWidthPx - dpToPx(16)) / 2);

        RelativeLayout.LayoutParams leftStickLp =
                new RelativeLayout.LayoutParams(
                        portrait ? halfWidthPx : ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);
        RelativeLayout.LayoutParams rightStickLp =
                new RelativeLayout.LayoutParams(
                        portrait ? halfWidthPx : ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);

        if (portrait) {
            if (mPosHoldLeftDock != null) {
                RelativeLayout.LayoutParams lDock =
                        (RelativeLayout.LayoutParams) mPosHoldLeftDock.getLayoutParams();
                lDock.addRule(RelativeLayout.BELOW, R.id.flight_status_row);
                mPosHoldLeftDock.setLayoutParams(lDock);
            }
            if (mPosHoldRightDock != null) {
                RelativeLayout.LayoutParams rDock =
                        (RelativeLayout.LayoutParams) mPosHoldRightDock.getLayoutParams();
                rDock.addRule(RelativeLayout.BELOW, R.id.flight_status_row);
                mPosHoldRightDock.setLayoutParams(rDock);
            }
            leftStickLp.addRule(RelativeLayout.BELOW, R.id.poshold_left_dock);
            leftStickLp.addRule(RelativeLayout.ALIGN_PARENT_LEFT, RelativeLayout.TRUE);
            leftStickLp.addRule(RelativeLayout.ALIGN_PARENT_START, RelativeLayout.TRUE);
            leftStickLp.bottomMargin = dpToPx(28);

            rightStickLp.addRule(RelativeLayout.BELOW, R.id.poshold_right_dock);
            rightStickLp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT, RelativeLayout.TRUE);
            rightStickLp.addRule(RelativeLayout.ALIGN_PARENT_END, RelativeLayout.TRUE);
            rightStickLp.bottomMargin = dpToPx(28);
        } else {
            if (mPosHoldLeftDock != null) {
                RelativeLayout.LayoutParams lDock =
                        (RelativeLayout.LayoutParams) mPosHoldLeftDock.getLayoutParams();
                lDock.addRule(RelativeLayout.BELOW, R.id.quick_toggles_row);
                mPosHoldLeftDock.setLayoutParams(lDock);
            }
            if (mPosHoldRightDock != null) {
                RelativeLayout.LayoutParams rDock =
                        (RelativeLayout.LayoutParams) mPosHoldRightDock.getLayoutParams();
                rDock.addRule(RelativeLayout.BELOW, R.id.imageButton_connect);
                mPosHoldRightDock.setLayoutParams(rDock);
            }
            leftStickLp.addRule(RelativeLayout.BELOW, R.id.poshold_left_dock);
            leftStickLp.addRule(RelativeLayout.LEFT_OF, R.id.video_view);
            leftStickLp.addRule(RelativeLayout.START_OF, R.id.video_view);

            rightStickLp.addRule(RelativeLayout.BELOW, R.id.poshold_right_dock);
            rightStickLp.addRule(RelativeLayout.RIGHT_OF, R.id.video_view);
            rightStickLp.addRule(RelativeLayout.END_OF, R.id.video_view);
        }
        mJoystickViewLeft.setLayoutParams(leftStickLp);
        mJoystickViewRight.setLayoutParams(rightStickLp);
        mJoystickViewLeft.requestLayout();
        mJoystickViewRight.requestLayout();
    }

    private void checkConsole() {
    }

    private void initializeMenuButtons() {
        mToggleConnectButton.setOnClickListener(new View.OnClickListener() {

            @Override
            public void onClick(View v) {
                TinyDroneLog.write("CONNECT", "Connect button pressed; log=" + TinyDroneLog.getPath());
                try {
                    if (mPresenter != null && mPresenter.getCrazyflie() != null && mPresenter.getCrazyflie().isConnected()) {
                        mPresenter.disconnect();
                    } else {
                        if (isCrazyradioAvailable(MainActivity.this)) {
                            connectCrazyradio();
                        } else {
                            connectBlePreChecks();
                        }
                    }
                } catch (IllegalStateException e) {
                    TinyDroneLog.write("CONNECT", "Connection rejected", e);
                    Toast.makeText(MainActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        findViewById(R.id.button_flight_diagnostics).setOnClickListener(v -> showFlightDiagnostics());
        mSettingsButton.setOnClickListener(new View.OnClickListener() {

            @Override
            public void onClick(View v) {
                boolean idleActive = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                        && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND
                        && mPosHoldArmedIdleMs > 0;
                if (mUdpConnected && PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                        && (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND || idleActive)) {
                    showToastie("飞行或怠速中已锁定设置，请先落地待命");
                    return;
                }
                Intent intent = new Intent(MainActivity.this, PreferencesActivity.class);
                startActivity(intent);
            }
        });
    }

    private void showFlightDiagnostics() {
        final FlightDiagnostics recorder = flightDiagnostics;
        final File saved = new File(getFilesDir(), "TinyDrone-flight.csv");
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle("飞行诊断")
                .setMessage(recorder == null ? "通过 Wi-Fi 连接后可录制飞控遥测。" : recorder.result)
                .setNegativeButton("关闭", null);
        if (recorder != null && recorder.isAlive()) {
            dialog.setPositiveButton("停止录制", (d, which) -> {
                recorder.recording = false;
                showToastie("正在保存。保存后可从「飞行诊断」导出。");
            });
        } else {
            dialog.setPositiveButton("开始录制", (d, which) -> {
                EspUdpDriver driver = mPresenter.getDiagnosticDriver();
                if (driver == null) {
                    showToastie("请先连接无人机 Wi-Fi");
                    return;
                }
                try {
                    flightDiagnostics = new FlightDiagnostics(driver, saved,
                            () -> showToastie(flightDiagnostics.result));
                    driver.diagnostics = flightDiagnostics;
                    flightDiagnostics.start();
                    showToastie("正在初始化诊断日志");
                } catch (RuntimeException e) {
                    showToastie("无法创建诊断文件");
                }
            });
            if (saved.length() > 0 && Build.VERSION.SDK_INT >= 19) {
                dialog.setNeutralButton("导出 CSV", (d, which) -> {
                    exportDiagnostics = saved;
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("text/csv");
                    intent.putExtra(Intent.EXTRA_TITLE, exportDiagnostics.getName());
                    startActivityForResult(intent, SAVE_FLIGHT_DIAGNOSTICS);
                });
            }
        }
        dialog.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SAVE_FLIGHT_DIAGNOSTICS || resultCode != RESULT_OK ||
                data == null || data.getData() == null || exportDiagnostics == null) return;
        final File source = exportDiagnostics;
        new Thread(() -> {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = getContentResolver().openOutputStream(data.getData())) {
                if (output == null) throw new IOException("Cannot open export file");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            } catch (IOException e) {
                showToastie("诊断日志导出失败");
                return;
            }
            showToastie("诊断日志已导出");
        }, "flight-diagnostics-export").start();
    }

    private void connectCrazyradio() {
        int radioChannel = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_RADIO_CHANNEL, mRadioChannelDefaultValue));
        int radioDatarate = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_RADIO_DATARATE, mRadioDatarateDefaultValue));
        mPresenter.connectCrazyradio(radioChannel, radioDatarate, mCacheDir);
    }

    private void connectBlePreChecks() {
        TinyDroneLog.write("CONNECT", "Starting connection pre-checks");
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
            Toast.makeText(this, Build.VERSION.SDK_INT + " does not support Bluetooth LE.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            Toast.makeText(this, "Device does not support Bluetooth LE.", Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(Manifest.permission.ACCESS_FINE_LOCATION, MY_PERMISSIONS_REQUEST_LOCATION);
        } else {
            connect();
        }
    }

    private void connect() {
        TinyDroneLog.write("CONNECT", "Permission/settings checks complete; selecting UDP");
        connectUDP();
    }

    private void connectBle() {
        boolean writeWithResponse = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_BLATENCY_BOOL, false);
        mPresenter.connectBle(writeWithResponse, mCacheDir);
    }

    private void connectUDP() {
        TinyDroneLog.write("CONNECT", "Calling MainPresenter.connectUDP");
        mPresenter.connectUDP(mCacheDir);
    }

    private void checkLocationSettings() {
        LocationManager service = (LocationManager) getSystemService(LOCATION_SERVICE);
        boolean isEnabled = service != null && service.isProviderEnabled(LocationManager.GPS_PROVIDER);
        if (!isEnabled) {
            final AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("Location Access");
            builder.setMessage("TinyDrone needs phone location for the RID remote-station position. Please enable location in system settings.");
            builder.setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                    startActivity(intent);
                }
            });
            builder.setNegativeButton(android.R.string.no, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    Log.d(LOG_TAG, "Location access request has been denied.");
                }
            });
            builder.show();
        } else {
            connect();
        }
    }

    private void requestPermissions(String permission, int request) {
        if (ContextCompat.checkSelfPermission(MainActivity.this, permission) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(MainActivity.this, new String[]{permission}, request);
        } else {
            checkLocationSettings();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String permissions[], int[] grantResults) {
        if (requestCode == MY_PERMISSIONS_REQUEST_LOCATION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                checkLocationSettings();
            } else {
                Toast.makeText(this, "Location permission is required for RID remote-station position.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mPreferences.getBoolean(PreferencesActivity.KEY_REQUEST_OPEN_FIRMWARE_UPDATE, false)) {
            mPreferences.edit()
                    .putBoolean(PreferencesActivity.KEY_REQUEST_OPEN_FIRMWARE_UPDATE, false)
                    .apply();
            if (mPresenter != null) mPresenter.disconnect();
        }
        findViewById(R.id.button_flight_diagnostics).setVisibility(
                mPreferences.getBoolean(PreferencesActivity.KEY_PREF_FLIGHT_DIAGNOSTICS, false)
                        ? View.VISIBLE : View.GONE);
        PreferencesActivity.setDefaultJoystickSize(this);
        mJoystickViewLeft.setPreferences(mPreferences);
        mJoystickViewRight.setPreferences(mPreferences);
        mControls.setControlConfig();
        mGamepadController.setControlConfig();
        mCarefreeMode = mPreferences.getBoolean(PREF_CAREFREE_MODE, false);
        boolean yawLocked = !mCarefreeMode && mPreferences.getBoolean(PREF_YAW_LOCKED, true);
        applyFlightModeState(mCarefreeMode, yawLocked);
        resetInputMethod();
        checkScreenLock();
        checkConsole();
        applyCameraFlipState();
        mRingEffectButton.setEnabled(false);
        mHeadlightButton.setEnabled(false);
        mBuzzerSoundButton.setEnabled(false);
        if (mPreferences.getBoolean(PreferencesActivity.KEY_PREF_IMMERSIVE_MODE_BOOL, false)) {
            setHideyBar();
        }
        if (!isAutoSaveLogEnabled() && mPosHoldCsvLogger.isAutoLogging()) {
            mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
            mPosHoldCsvLogger.cancelLogging();
        }
        syncPosHoldButtons();
        if (mDroneWebClient != null && !mUdpConnected) {
            mDroneWebClient.probeFeaturesAsync();
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.d(LOG_TAG, "onPause()");
        mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
        clearPosHoldEstopConfirm();
        if (mControls != null) {
            mControls.resetAxisValues();
        }
        if (mController != null) {
            mController.disable();
        }
        updateFlightData();
        mPresenter.disconnect();
    }

    @Override
    protected void onDestroy() {
        if (flightDiagnostics != null) flightDiagnostics.recording = false;
        mUiHandler.removeCallbacksAndMessages(null);
        if (mDroneWebClient != null) {
            mDroneWebClient.stop();
        }
        stopLowBatteryWarning();
        unregisterReceiver(mUsbReceiver);
        if (mSoundPool != null) {
            mSoundPool.release();
            mSoundPool = null;
        }
        mPresenter.onDestroy();
        if (mVideoReceiver != null) {
            mVideoReceiver.shutdown();
            mVideoReceiver = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (mDoubleBackToExitPressedOnce) {
            super.onBackPressed();
            return;
        }
        this.mDoubleBackToExitPressedOnce = true;
        Toast.makeText(this, "Please click BACK again to exit", Toast.LENGTH_SHORT).show();
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                mDoubleBackToExitPressedOnce = false;
            }
        }, 2000);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (mPreferences.getBoolean(PreferencesActivity.KEY_PREF_IMMERSIVE_MODE_BOOL, false) && hasFocus) {
            new Handler().postDelayed(new Runnable() {
                @Override
                public void run() {
                    setHideyBar();
                }
            }, 2000);
        }
    }

    @TargetApi(Build.VERSION_CODES.KITKAT)
    private void setHideyBar() {
        int uiOptions = getWindow().getDecorView().getSystemUiVisibility();
        int newUiOptions = uiOptions;

        if (Build.VERSION.SDK_INT >= 14) {
            newUiOptions |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        }
        if (Build.VERSION.SDK_INT >= 16) {
            newUiOptions |= View.SYSTEM_UI_FLAG_FULLSCREEN;
        }
        if (Build.VERSION.SDK_INT >= 18) {
            newUiOptions |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        }
        getWindow().getDecorView().setSystemUiVisibility(newUiOptions);
    }

    public void updateFlightData() {
        if (mFlightDataView != null && mController != null) {
            mFlightDataView.updateFlightData(
                    mController.getPitch(), mController.getRoll(),
                    mController.getThrust(), mController.getYaw());
        }
    }

    public void appendToConsole(String text) {
        Log.d(LOG_TAG, text);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_CLASS_JOYSTICK) != 0
                && event.getAction() == MotionEvent.ACTION_MOVE
                && mController instanceof GamepadController) {
            mGamepadController.dealWithMotionEvent(event);
            updateFlightData();
            return true;
        } else {
            return super.dispatchGenericMotionEvent(event);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (isJoystickButton(event.getKeyCode()) && mController instanceof GamepadController) {
            mGamepadController.dealWithKeyEvent(event);
            if (!Build.MODEL.toUpperCase(Locale.getDefault()).contains("OUYA")) {
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private static boolean isJoystickButton(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
            default:
                return KeyEvent.isGamepadButton(keyCode);
        }
    }

    private void resetInputMethod() {
        mController.disable();
        updateFlightData();
        switch (mControls.getControllerType()) {
            case 0:
                if (mControls.isUseGyro()) {
                    mController = new GyroscopeController(mControls, this, mJoystickViewLeft, mJoystickViewRight);
                } else {
                    mController = new TouchController(mControls, this, mJoystickViewLeft, mJoystickViewRight);
                }
                break;
            case 1:
                mController = mGamepadController;
                break;
            default:
                break;
        }
        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        if (mController instanceof TouchController) {
            ((TouchController) mController).setAltitudeHoldControl(assisted);
            ((TouchController) mController).setOuterRingPalmRejection(
                    mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
        }
        mController.enable();
        Toast.makeText(this, "Using " + mController.getControllerName(), Toast.LENGTH_SHORT).show();
    }

    private final BroadcastReceiver mUsbReceiver = new BroadcastReceiver() {

        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if ((MainActivity.this.getPackageName() + ".USB_PERMISSION").equals(action)) {
                synchronized (this) {
                    UsbDevice device = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                        if (device != null) {
                            Toast.makeText(MainActivity.this, "Crazyradio attached", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            }
            if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                UsbDevice device = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                if (device != null && UsbLinkAndroid.isUsbDevice(device, Crazyradio.CRADIO_VID, Crazyradio.CRADIO_PID)) {
                    Toast.makeText(MainActivity.this, "Crazyradio detached", Toast.LENGTH_SHORT).show();
                    playSound(mSoundDisconnect);
                    if (mPresenter != null && mPresenter.getCrazyflie() != null) {
                        mPresenter.disconnect();
                    }
                }
            }
            if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                UsbDevice device = (UsbDevice) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                if (device != null && UsbLinkAndroid.isUsbDevice(device, Crazyradio.CRADIO_VID, Crazyradio.CRADIO_PID)) {
                    Toast.makeText(MainActivity.this, "Crazyradio attached", Toast.LENGTH_SHORT).show();
                    playSound(mSoundConnect);
                }
            }
        }
    };

    private void playSound(int sound) {
        if (mLoaded && mSoundPool != null) {
            float volume = 1.0f;
            mSoundPool.play(sound, volume, volume, 1, 0, 1f);
        }
    }

    public void switchLedRingEffect(View view) {
        if (mPresenter != null) {
            mPresenter.runAltAction("ring.effect");
        }
    }

    public void toggleHeadlight(View view) {
        if (mPresenter != null) {
            mPresenter.runAltAction("ring.headlightEnable");
        }
    }

    public void playBuzzerSound(View view) {
        if (mPresenter != null) {
            mPresenter.runAltAction("sound.effect:10");
        }
    }

    public MainPresenter getPresenter() {
        return mPresenter;
    }

    public IController getController() {
        return mController;
    }

    public Controls getControls() {
        return mControls;
    }

    public void setFlightTelemetry(float relativeHeight, int flightMode, int ridOperationState) {
        setRelativeHeight(relativeHeight);
        if (mPresenter != null) mPresenter.onFlightTelemetry(flightMode, ridOperationState);
    }

    public void setRelativeHeight(final float relativeHeight) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mFlightDataView != null) mFlightDataView.updateRelativeHeight(relativeHeight);
            }
        });
    }

    public void configureAltitudeHoldControl(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mController instanceof TouchController) {
                    ((TouchController) mController).setAltitudeHoldControl(enabled);
                }
                mPreferences.edit()
                        .putBoolean(PreferencesActivity.KEY_RUNTIME_ALTITUDE_HOLD_ACTIVE, enabled)
                        .apply();
            }
        });
    }

    public void setAltitudeHoldState(final int state) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mFlightDataView != null) mFlightDataView.setAltitudeHoldState(state);
            }
        });
    }

    public void lockAltitudeHoldAfterLanding() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mController instanceof TouchController) {
                    ((TouchController) mController).lockAltitudeHoldAfterLanding();
                }
            }
        });
    }

    public void setRidOperationState(final int state) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mFlightDataView != null) mFlightDataView.setRidOperationState(state);
            }
        });
    }

    public static boolean isCrazyradioAvailable(Context context) {
        UsbManager usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        if (usbManager == null) {
            throw new IllegalArgumentException("UsbManager == null!");
        }
        List<UsbDevice> usbDeviceList = UsbLinkAndroid.findUsbDevices(usbManager, (short) Crazyradio.CRADIO_VID, (short) Crazyradio.CRADIO_PID);
        return !usbDeviceList.isEmpty();
    }

    public void setBatteryLevel(final float battery) {
        final boolean hasReading = battery > 0.0f;
        final boolean criticalBattery = hasReading && battery < CRITICAL_BATTERY_VOLTAGE;
        final boolean amberBattery = hasReading && battery >= CRITICAL_BATTERY_VOLTAGE
                && battery < LOW_BATTERY_AMBER_VOLTAGE;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!hasReading) {
                    mTextView_battery.setText(R.string.battery_text_placeholder);
                    mTextView_battery.setTextColor(Color.BLACK);
                    setLowBatteryWarning(false);
                    return;
                }
                mTextView_battery.setText(format(R.string.battery_text, battery));
                if (criticalBattery) {
                    mTextView_battery.setTextColor(Color.parseColor("#D32F2F"));
                } else if (amberBattery) {
                    mTextView_battery.setTextColor(Color.parseColor("#E68A00"));
                } else {
                    mTextView_battery.setTextColor(Color.BLACK);
                }
                setLowBatteryWarning(criticalBattery);
            }
        });
    }

    private void setLowBatteryWarning(boolean enabled) {
        if (enabled == mLowBatteryWarningActive) return;
        if (!enabled) {
            stopLowBatteryWarning();
            return;
        }
        mLowBatteryWarningActive = true;
        mBatteryWarningRed = false;
        mBatteryWarningHandler.post(mBatteryWarningRunnable);
    }

    private void stopLowBatteryWarning() {
        mLowBatteryWarningActive = false;
        mBatteryWarningRed = false;
        mBatteryWarningHandler.removeCallbacks(mBatteryWarningRunnable);
        if (mBatteryIcon != null) mBatteryIcon.clearColorFilter();
    }

    private void setYawLocked(boolean locked) {
        mJoystickViewLeft.setHorizontalLocked(locked);
        if (mControls != null) mControls.setYawLocked(locked);
        mPreferences.edit().putBoolean(PREF_YAW_LOCKED, locked).apply();
        int background = locked ? R.drawable.custom_button : R.drawable.custom_button_seledted;
        mJoystickLeftHLock.setBackgroundDrawable(getResources().getDrawable(background));
    }

    private void setCarefreeMode(boolean enabled) {
        if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
            enabled = false;
        }
        mCarefreeMode = enabled;
        mPreferences.edit().putBoolean(PREF_CAREFREE_MODE, enabled).apply();
        if (mCarefreeModeToggle != null) {
            mCarefreeModeToggle.setBackgroundResource(enabled
                    ? R.drawable.custom_button_connected : R.drawable.custom_button);
        }
    }

    private void applyFlightModeState(boolean carefreeEnabled, boolean yawLocked) {
        if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
            carefreeEnabled = false;
        }
        if (carefreeEnabled) yawLocked = false;
        if (yawLocked) carefreeEnabled = false;
        setCarefreeMode(carefreeEnabled);
        setYawLocked(yawLocked);
    }

    public boolean isCarefreeMode() {
        return mCurrentFlightMode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD && mCarefreeMode;
    }

    private void applyCameraFlipState() {
        boolean enabled = mPreferences.getBoolean(
                PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false);
        boolean horizontal = enabled && mPreferences.getBoolean(
                PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, true);
        boolean vertical = enabled && mPreferences.getBoolean(
                PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, true);
        if (mCameraFlipToggle != null) {
            mCameraFlipToggle.setBackgroundResource(enabled ?
                    R.drawable.custom_button_connected : R.drawable.custom_button);
        }
        if (mVideoView != null) {
            mVideoView.setScaleX(horizontal ? -1.0f : 1.0f);
            mVideoView.setScaleY(vertical ? -1.0f : 1.0f);
        }
    }

    public synchronized void ensureVideoReceiver() {
        if (mVideoReceiver != null && mVideoReceiver.isAlive()) return;
        mVideoReceiver = new UdpVideoReceiver(new UdpVideoReceiver.Listener() {
            @Override
            public void onVideoFrame(final Bitmap frame) {
                postLatestVideoFrame(frame);
            }

            @Override
            public void onVideoStatus(final String status) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        mVideoStatusView.setText(status);
                        mVideoStatusView.setVisibility(View.VISIBLE);
                        resetVideoFps();
                    }
                });
            }
        });
        mVideoReceiver.start();
    }

    public synchronized void setVideoConnectionExpected(boolean expected) {
        ensureVideoReceiver();
        mVideoReceiver.setVideoExpected(expected);
        if (!expected) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    mVideoStatusView.setVisibility(View.GONE);
                    resetVideoFps();
                }
            });
        }
    }

    private void postLatestVideoFrame(Bitmap frame) {
        synchronized (mVideoFrameLock) {
            if (mPendingVideoFrame != null) mPendingVideoFrame.recycle();
            mPendingVideoFrame = frame;
            if (mVideoFramePosted) return;
            mVideoFramePosted = true;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Bitmap latest;
                synchronized (mVideoFrameLock) {
                    latest = mPendingVideoFrame;
                    mPendingVideoFrame = null;
                    mVideoFramePosted = false;
                }
                if (latest != null) {
                    mVideoView.setImageBitmap(latest);
                    mVideoStatusView.setVisibility(View.GONE);
                    updateVideoFps();
                }
            }
        });
    }

    private void updateVideoFps() {
        long now = SystemClock.elapsedRealtime();
        if (mVideoFpsWindowStartMs == 0L) mVideoFpsWindowStartMs = now;
        mVideoFpsFrameCount++;
        long elapsed = now - mVideoFpsWindowStartMs;
        if (elapsed >= 1000L) {
            mFlightDataView.updateVideoFps(mVideoFpsFrameCount * 1000.0f / elapsed);
            mVideoFpsWindowStartMs = now;
            mVideoFpsFrameCount = 0;
        }
    }

    private void resetVideoFps() {
        mVideoFpsWindowStartMs = 0L;
        mVideoFpsFrameCount = 0;
        if (mFlightDataView != null) mFlightDataView.updateVideoFps(0.0f);
    }

    public void setLinkQualityText(final String quality) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mTextView_linkQuality.setText(format(R.string.linkQuality_text, quality));
            }
        });
    }

    private String format(int identifier, Object o) {
        return String.format(getResources().getString(identifier), o);
    }

    public void showToastie(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    public void setConnectionButtonConnected() {
        setConnectionButtonBackground(R.drawable.custom_button_connected);
    }

    public void setConnectionButtonConnectedBle() {
        setConnectionButtonBackground(R.drawable.custom_button_connected_ble);
    }

    public void setConnectionButtonDisconnected() {
        setConnectionButtonBackground(R.drawable.custom_button);
    }

    public void setConnectionButtonBackground(final int drawable) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mToggleConnectButton.setBackgroundDrawable(getResources().getDrawable(drawable));
            }
        });
    }

    public void setBuzzerSoundButtonEnablement(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mBuzzerSoundButton.setEnabled(enabled);
            }
        });
    }

    public void setRingEffectButtonEnablement(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mRingEffectButton.setEnabled(enabled);
            }
        });
    }

    public void setHeadlightButtonEnablement(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mHeadlightButton.setEnabled(enabled);
            }
        });
    }

    public void toggleHeadlightButtonColor(final boolean toggle) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                mHeadlightButton.setColorFilter(toggle ? Color.parseColor("#00FF00") : Color.BLACK);
            }
        });
    }

    public void disableButtonsAndResetBatteryLevel() {
        setRingEffectButtonEnablement(false);
        setHeadlightButtonEnablement(false);
        setBuzzerSoundButtonEnablement(false);
        setBatteryLevel(-1.0f);
    }
}
