package se.bitcraze.crazyfliecontrol2;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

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
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.provider.Settings;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.MobileAnarchy.Android.Widgets.Joystick.JoystickView;
import com.tinydrone.android.R;

public class MainActivity extends EspActivity {

    private static final String LOG_TAG = "CrazyflieControl";
    private static final int MY_PERMISSIONS_REQUEST_LOCATION = 42;
    public static final String PREF_CAREFREE_MODE = "tinydrone_carefree_mode";
    public static final String PREF_YAW_LOCKED = "tinydrone_yaw_locked";
    private static final String PREF_FLIGHT_MODE_DEFAULTS_V2 = "tinydrone_flight_mode_defaults_v2";
    private static final String PREF_WEB_SYNC_DEFAULTS_V3 = "tinydrone_web_sync_defaults_v3";
    private static final String PREF_WEB_SYNC_DEFAULTS_V4 = "tinydrone_web_sync_defaults_v4";
    private static final String PREF_CAMERA_FLIP_MIGRATED_V2 = "tinydrone_camera_flip_migrated_v2";
    private static final String PREF_XMODE_UNIFIED_MIGRATED_V1 = "tinydrone_xmode_unified_migrated_v1";

    // Synchronized with Web UI battery thresholds (<3.60V amber low, <3.40V critical red)
    private static final float LOW_BATTERY_AMBER_VOLTAGE = 3.60f;
    private static final float CRITICAL_BATTERY_VOLTAGE = 3.40f;
    private static final long LOW_BATTERY_BLINK_INTERVAL_MS = 900L;

    // Joysticks & labels
    private LinearLayout mStickWrapLeft;
    private LinearLayout mStickWrapRight;
    private JoystickView mJoystickViewLeft;
    private JoystickView mJoystickViewRight;
    private TextView mStickLeftLabel;
    private TextView mStickRightLabel;
    private FlightDataView mFlightDataView;
    private volatile boolean mCarefreeMode;

    // Top-Left & Top-Right Frosted HUD
    private RelativeLayout mHudTopBar;
    private TextView mHudModeLabel;
    private TextView mHudHeightSep;
    private TextView mHudRelativeHeight;
    private View mLiveDotView;
    private TextView mVideoStatsText;
    private TextView mPosHoldDiagView;

    private LinearLayout mConnectPillBtn;
    private HudIconView mConnectLinkIcon;
    private TextView mConnectLabel;

    private LinearLayout mBatteryPill;
    private BatteryMeterView mBatteryMeter;
    private TextView mTextView_battery;

    private LinearLayout mYawQuickBtn;
    private HudIconView mYawQuickIcon;
    private TextView mYawQuickLabel;

    private LinearLayout mOrientationQuickBtn;
    private HudIconView mOrientationQuickIcon;
    private TextView mOrientationQuickLabel;

    private FrameLayout mSettingsCircleBtn;
    private HudIconView mSettingsGearIcon;

    // Bottom-Center Assisted Action Dock & Floating Status Toast
    private LinearLayout mActionDock;
    private TextView mPhIdleBtn;
    private TextView mPhTakeoffBtn;
    private TextView mPhLandBtn;
    private TextView mPhEstopBtn;
    private TextView mPosHoldStatusBanner;

    // In-App Frosted Settings Overlay Modal
    private FrameLayout mSettingsOverlay;
    private ScrollView mSettingsCardScroll;
    private TextView mSettingsFwVersionValue;
    private SeekBar mSettingsRollSeek;
    private SeekBar mSettingsPitchSeek;
    private TextView mSettingsRollVal;
    private TextView mSettingsPitchVal;

    private LinearLayout mSwRowWidescreen;
    private TextView mSwTxtWidescreen;
    private HudSwitchTrackView mSwTrkWidescreen;

    private LinearLayout mSwRowAdaptiveQs;
    private TextView mSwTxtAdaptiveQs;
    private HudSwitchTrackView mSwTrkAdaptiveQs;

    private LinearLayout mSwRowVideoCover;
    private TextView mSwTxtVideoCover;
    private HudSwitchTrackView mSwTrkVideoCover;

    private LinearLayout mSwRowDetailDiag;
    private TextView mSwTxtDetailDiag;
    private HudSwitchTrackView mSwTrkDetailDiag;

    private LinearLayout mSwRowCameraFlip;
    private TextView mSwTxtCameraFlip;
    private HudSwitchTrackView mSwTrkCameraFlip;

    private LinearLayout mSwRowYawLock;
    private TextView mSwTxtYawLock;
    private HudSwitchTrackView mSwTrkYawLock;

    private LinearLayout mSwRowCarefree;
    private TextView mSwTxtCarefree;
    private HudSwitchTrackView mSwTrkCarefree;

    private LinearLayout mSwRowRotationLock;
    private TextView mSwTxtRotationLock;
    private HudSwitchTrackView mSwTrkRotationLock;

    private LinearLayout mSwRowAutoLog;
    private TextView mSwTxtAutoLog;
    private HudSwitchTrackView mSwTrkAutoLog;

    private LinearLayout mSwRowPdcaLearning;
    private TextView mSwTxtPdcaLearning;
    private HudSwitchTrackView mSwTrkPdcaLearning;

    private LinearLayout mCameraFlipOptionsRow;
    private LinearLayout mFlipOptHorizontal;
    private HudIconView mFlipChkHorizontal;
    private LinearLayout mFlipOptVertical;
    private HudIconView mFlipChkVertical;
    private TextView mSettingsOrientationBtn;

    private boolean mUpdatingSettingsControls = false;
    private boolean mDesiredPortraitMode = false;
    private int mSafeInsetLeftPx = 0;
    private int mSafeInsetRightPx = 0;
    private int mSafeInsetTopPx = 0;

    private DroneWebClient mDroneWebClient;
    private final PosHoldCsvLogger mPosHoldCsvLogger = new PosHoldCsvLogger();
    private final Handler mUiHandler = new Handler();

    private volatile boolean mUdpConnected;
    private volatile boolean mControlReady;
    private volatile int mCurrentFlightMode = PosHoldTelemetry.FLIGHT_MODE_STABILIZE;
    private volatile boolean mFlightModeSyncedFromDrone = false;
    private volatile int mCurrentAltSensorCfg = 0;
    private volatile int mPosHoldPhase = PosHoldTelemetry.PHASE_GROUND;
    private volatile int mPosHoldReason = 0;
    private volatile int mPosHoldArmedIdleMs = 0;
    private volatile float mLatestRelativeHeightM = Float.NaN;
    private volatile PosHoldTelemetry mLastPosHoldTelemetry;
    private volatile long mLastFullTelemetryAtMs = 0L;
    private boolean mPosHoldEstopArmed = false;
    private int mLastShownMcSeq = 0;
    private int mLastMotorCheckFlags = 0;
    private String mLastMotorCheckSummary = "";
    private boolean mStabilizeThrottleActive = false;

    // Lightweight per-flight motor installation hint tracker (read-only telemetry observer)
    private long mFlightLastSampleUptimeMs = 0L;
    private float mTakeoffPrevCmdRoll = Float.NaN;
    private float mTakeoffPrevCmdPitch = Float.NaN;
    private float mTakeoffPrevDRoll = 0.0f;
    private float mTakeoffPrevDPitch = 0.0f;
    private int mTakeoffStepCount = 0;
    private int mTakeoffFlipCount = 0;
    private double mTakeoffStepAbsSum = 0.0;
    private boolean mFlightTakeoffShudderDetected = false;

    private float mFlightPrevYawDeg = Float.NaN;
    private long mFlightYawStrainMs = 0L;
    private double mHoverCalmYawWeightedSum = 0.0;
    private double mHoverCalmDurationSec = 0.0;
    private int mHoverCalmSampleCount = 0;
    private int mFlightTightYawDir = 0;
    private boolean mHoverMildHintShown = false;
    private String mPostFlightYawAdvice = "";

    private final Runnable mMotorCheckEarlyFetchRunnable = () -> {
        if (mUdpConnected && mDroneWebClient != null
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
            mDroneWebClient.fetchTelemetryOnceAsync();
        }
    };

    private final Runnable mMotorCheckFallbackFetchRunnable = () -> {
        if (mUdpConnected && mDroneWebClient != null
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
            mDroneWebClient.fetchTelemetryOnceAsync();
        }
    };

    private MainPresenter mPresenter;

    private final Runnable mStatusAutoDimRunnable = () -> {
        if (mUdpConnected && mPosHoldStatusBanner != null) {
            mPosHoldStatusBanner.setVisibility(View.GONE);
        }
    };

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

    // OpenGL ES 2.0 video stage & 1s FPS ticker
    private GlVideoSurfaceView mVideoView;
    private TextView mVideoStatusView;
    private UdpVideoReceiver mVideoReceiver;
    private volatile int mDisplayedFrameCount = 0;
    private final AtomicBoolean mVideoLiveUiShown = new AtomicBoolean(false);
    private boolean mGlSurfacePaused = false;
    private boolean mResumeUdpAfterPreferences = false;
    private long mVideoFpsWindowStartMs = 0L;
    private boolean mVideoStatsRunning = false;
    private int mVideoLogTickMod = 0;
    private volatile float mLastKnownBatteryV = -1.0f;

    private final Runnable mVideoStatsTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mVideoStatsRunning) return;
            long now = SystemClock.elapsedRealtime();
            if (mVideoFpsWindowStartMs == 0L) {
                mVideoFpsWindowStartMs = now;
            } else {
                long elapsed = now - mVideoFpsWindowStartMs;
                if (elapsed >= 500L) {
                    int dispCnt = mDisplayedFrameCount;
                    mDisplayedFrameCount = 0;
                    int rxCnt = (mVideoReceiver != null)
                            ? mVideoReceiver.getAndResetReceivedFrameCount() : dispCnt;
                    mVideoFpsWindowStartMs = now;

                    float fps = (dispCnt * 1000.0f) / elapsed;
                    float rxFps = (rxCnt * 1000.0f) / elapsed;
                    if (mLiveDotView != null) {
                        mLiveDotView.setBackgroundResource(fps > 0.1f
                                ? R.drawable.hud_live_dot_active
                                : R.drawable.hud_live_dot_idle);
                    }
                    if (mVideoStatsText != null) {
                        if (isShowDetailDiagEnabled() && rxFps > 0.0f) {
                            int w = (mVideoView != null) ? mVideoView.getLastFrameWidth() : 0;
                            int h = (mVideoView != null) ? mVideoView.getLastFrameHeight() : 0;
                            String resTag = (w > 0 && h > 0) ? (" · " + w + "×" + h) : "";
                            mVideoStatsText.setText(String.format(Locale.US,
                                    "LIVE · %.1f FPS (收%.1f%s)", fps, rxFps, resTag));
                        } else {
                            mVideoStatsText.setText(String.format(Locale.US,
                                    "LIVE · %d FPS", Math.round(fps)));
                        }
                    }
                    if (mFlightDataView != null) {
                        mFlightDataView.updateVideoFps(fps);
                    }
                    mVideoLogTickMod++;
                    if (mUdpConnected && mVideoLogTickMod >= 3) {
                        mVideoLogTickMod = 0;
                        int w = (mVideoView != null) ? mVideoView.getLastFrameWidth() : 0;
                        int h = (mVideoView != null) ? mVideoView.getLastFrameHeight() : 0;
                        TinyDroneLog.write("VIDEO_DIAG", String.format(Locale.US,
                                "disp=%.1ffps rx=%.1ffps res=%dx%d mode=%d phase=%d bat=%.2fV yaw=%s",
                                fps, rxFps, w, h, mCurrentFlightMode, mPosHoldPhase,
                                mLastKnownBatteryV, isYawCurrentlyLocked() ? "LOCK" : "ON"));
                    }
                }
            }
            mUiHandler.postDelayed(this, 1000L);
        }
    };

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

    private ImageButton mRingEffectButton;
    private ImageButton mHeadlightButton;
    private ImageButton mBuzzerSoundButton;
    private File mCacheDir;

    private TextView mTextView_linkQuality;
    private static final int SAVE_FLIGHT_DIAGNOSTICS = 83;
    private FlightDiagnostics flightDiagnostics;
    private File exportDiagnostics;

    private final Handler mBatteryWarningHandler = new Handler();
    private boolean mLowBatteryWarningActive;
    private boolean mBatteryWarningBlinkOn;
    private final Runnable mBatteryWarningRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mLowBatteryWarningActive || mBatteryPill == null) return;
            mBatteryWarningBlinkOn = !mBatteryWarningBlinkOn;
            mBatteryPill.setAlpha(mBatteryWarningBlinkOn ? 0.62f : 1.0f);
            mBatteryWarningHandler.postDelayed(this, LOW_BATTERY_BLINK_INTERVAL_MS);
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureEdgeToEdgeWindow();
        setContentView(R.layout.activity_main);

        mPresenter = new MainPresenter(this);

        setDefaultPreferenceValues();
        migrateWebSyncDefaultsIfNeeded();

        mPreferences.edit()
                .putBoolean(PreferencesActivity.KEY_RUNTIME_ALTITUDE_HOLD_ACTIVE, false)
                .apply();

        bindHudViews();
        bindInAppSettingsModal();

        setBatteryLevel(-1.0f);
        setLinkQualityText("N/A");

        mControls = new Controls(this, mPreferences);
        mControls.setDefaultPreferenceValues(getResources());

        mStickWrapLeft = (LinearLayout) findViewById(R.id.stick_wrap_left);
        mStickWrapRight = (LinearLayout) findViewById(R.id.stick_wrap_right);
        mJoystickViewLeft = (JoystickView) findViewById(R.id.joystick_left);
        mJoystickViewRight = (JoystickView) findViewById(R.id.joystick_right);
        mJoystickViewRight.setLeft(false);
        mStickLeftLabel = (TextView) findViewById(R.id.stick_left_label);
        mStickRightLabel = (TextView) findViewById(R.id.stick_right_label);

        mController = new TouchController(mControls, this, mJoystickViewLeft, mJoystickViewRight);

        if (!mPreferences.getBoolean(PREF_FLIGHT_MODE_DEFAULTS_V2, false)) {
            mPreferences.edit()
                    .putBoolean(PREF_CAREFREE_MODE, false)
                    .putBoolean(PREF_YAW_LOCKED, true)
                    .putBoolean(PREF_FLIGHT_MODE_DEFAULTS_V2, true)
                    .apply();
        }
        mCarefreeMode = mPreferences.getBoolean(PREF_CAREFREE_MODE, false);
        applyFlightModeState(mCarefreeMode,
                !mCarefreeMode && mPreferences.getBoolean(PREF_YAW_LOCKED, true));

        mGamepadController = new GamepadController(mControls, this, mPreferences);
        mGamepadController.setDefaultPreferenceValues(getResources());

        initializeMenuButtons();
        initializeAssistedFlightControls();

        mFlightDataView = (FlightDataView) findViewById(R.id.flightdataview);
        if (mFlightDataView != null) {
            mFlightDataView.attachStatusViews(
                    (TextView) findViewById(R.id.rid_operation_status),
                    (TextView) findViewById(R.id.altitude_hold_status));
        }

        mVideoView = (GlVideoSurfaceView) findViewById(R.id.video_view);
        mVideoStatusView = (TextView) findViewById(R.id.video_status);
        WifiLinkBooster.warmUp(this);
        applyCameraFlipState();
        applyVideoFitState();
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
                runOnUiThread(() -> {
                    if (connected && mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                        syncPdcaLearningToDrone();
                    }
                    syncPosHoldButtons();
                });
            }
        });
        mDroneWebClient.setDesiredVideoConfig(isUdpWidescreenEnabled(), isAdaptiveQsEnabled());
        mDroneWebClient.setDesiredPdcaLearning(isPdcaLearningEnabled());

        IntentFilter filter = new IntentFilter();
        filter.addAction(this.getPackageName() + ".USB_PERMISSION");
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        registerReceiver(mUsbReceiver, filter);

        initializeSounds();
        setCacheDir();
        mDesiredPortraitMode = isCurrentlyPortrait();
        applyResponsiveLayoutForOrientation();
        refreshSettingsModalFromPreferences();
        updateHudModeAndHeightPill();
        syncPosHoldButtons();
    }

    private void configureEdgeToEdgeWindow() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        setHideyBar();
    }

    private void bindHudViews() {
        mHudTopBar = (RelativeLayout) findViewById(R.id.hud_topbar);
        mHudModeLabel = (TextView) findViewById(R.id.hud_mode_label);
        mHudHeightSep = (TextView) findViewById(R.id.hud_height_sep);
        mHudRelativeHeight = (TextView) findViewById(R.id.hud_relative_height);
        mLiveDotView = findViewById(R.id.live_dot);
        mVideoStatsText = (TextView) findViewById(R.id.video_stats_text);
        mPosHoldDiagView = (TextView) findViewById(R.id.poshold_diag);

        mConnectPillBtn = (LinearLayout) findViewById(R.id.connect_pill_btn);
        mConnectLinkIcon = (HudIconView) findViewById(R.id.connect_link_icon);
        mConnectLabel = (TextView) findViewById(R.id.connect_label);
        if (mConnectLinkIcon != null) {
            mConnectLinkIcon.setIconType(HudIconView.ICON_LINK);
            mConnectLinkIcon.setIconColor(0xD1FFFFFF);
        }

        mBatteryPill = (LinearLayout) findViewById(R.id.battery_pill);
        mBatteryMeter = (BatteryMeterView) findViewById(R.id.battery_meter);
        mTextView_battery = (TextView) findViewById(R.id.battery_text);
        mTextView_linkQuality = (TextView) findViewById(R.id.linkQuality_text);

        mYawQuickBtn = (LinearLayout) findViewById(R.id.yaw_quick_btn);
        mYawQuickIcon = (HudIconView) findViewById(R.id.yaw_quick_icon);
        mYawQuickLabel = (TextView) findViewById(R.id.yaw_quick_label);
        if (mYawQuickIcon != null) {
            mYawQuickIcon.setIconType(HudIconView.ICON_YAW_ROTATE);
            mYawQuickIcon.setIconColor(0xD9FFFFFF);
        }
        if (mYawQuickBtn != null) {
            mYawQuickBtn.setOnClickListener(v -> toggleYawQuickFromHud());
        }

        mOrientationQuickBtn = (LinearLayout) findViewById(R.id.orientation_quick_btn);
        mOrientationQuickIcon = (HudIconView) findViewById(R.id.orientation_quick_icon);
        mOrientationQuickLabel = (TextView) findViewById(R.id.orientation_quick_label);
        if (mOrientationQuickIcon != null) {
            mOrientationQuickIcon.setIconType(HudIconView.ICON_ROTATE_PHONE);
            mOrientationQuickIcon.setIconColor(0xEBFFFFFF);
        }
        if (mOrientationQuickBtn != null) {
            mOrientationQuickBtn.setOnClickListener(v -> toggleScreenOrientation());
        }

        mSettingsCircleBtn = (FrameLayout) findViewById(R.id.settings_circle_btn);
        mSettingsGearIcon = (HudIconView) findViewById(R.id.settings_gear_icon);
        if (mSettingsGearIcon != null) {
            mSettingsGearIcon.setIconType(HudIconView.ICON_GEAR);
            mSettingsGearIcon.setIconColor(0xF2FFFFFF);
        }

        if (Build.VERSION.SDK_INT >= 20 && mHudTopBar != null) {
            final View root = findViewById(R.id.root_layout);
            if (root != null) {
                root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                    @Override
                    public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                        if (Build.VERSION.SDK_INT >= 28 && insets != null) {
                            DisplayCutout cutout = insets.getDisplayCutout();
                            if (cutout != null) {
                                mSafeInsetLeftPx = cutout.getSafeInsetLeft();
                                mSafeInsetRightPx = cutout.getSafeInsetRight();
                                mSafeInsetTopPx = cutout.getSafeInsetTop();
                                applyResponsiveLayoutForOrientation();
                            }
                        }
                        return insets;
                    }
                });
            }
        }
    }

    private void bindInAppSettingsModal() {
        mSettingsOverlay = (FrameLayout) findViewById(R.id.settings_panel_overlay);
        mSettingsCardScroll = (ScrollView) findViewById(R.id.settings_card_scroll);
        mSettingsFwVersionValue = (TextView) findViewById(R.id.settings_fw_version_value);
        mSettingsRollSeek = (SeekBar) findViewById(R.id.settings_roll_trim_seek);
        mSettingsPitchSeek = (SeekBar) findViewById(R.id.settings_pitch_trim_seek);
        mSettingsRollVal = (TextView) findViewById(R.id.settings_roll_trim_val);
        mSettingsPitchVal = (TextView) findViewById(R.id.settings_pitch_trim_val);

        mSwRowWidescreen = (LinearLayout) findViewById(R.id.sw_row_widescreen);
        mSwTxtWidescreen = (TextView) findViewById(R.id.sw_txt_widescreen);
        mSwTrkWidescreen = (HudSwitchTrackView) findViewById(R.id.sw_trk_widescreen);

        mSwRowAdaptiveQs = (LinearLayout) findViewById(R.id.sw_row_adaptive_qs);
        mSwTxtAdaptiveQs = (TextView) findViewById(R.id.sw_txt_adaptive_qs);
        mSwTrkAdaptiveQs = (HudSwitchTrackView) findViewById(R.id.sw_trk_adaptive_qs);

        mSwRowVideoCover = (LinearLayout) findViewById(R.id.sw_row_video_cover);
        mSwTxtVideoCover = (TextView) findViewById(R.id.sw_txt_video_cover);
        mSwTrkVideoCover = (HudSwitchTrackView) findViewById(R.id.sw_trk_video_cover);

        mSwRowDetailDiag = (LinearLayout) findViewById(R.id.sw_row_detail_diag);
        mSwTxtDetailDiag = (TextView) findViewById(R.id.sw_txt_detail_diag);
        mSwTrkDetailDiag = (HudSwitchTrackView) findViewById(R.id.sw_trk_detail_diag);

        mSwRowCameraFlip = (LinearLayout) findViewById(R.id.sw_row_camera_flip);
        mSwTxtCameraFlip = (TextView) findViewById(R.id.sw_txt_camera_flip);
        mSwTrkCameraFlip = (HudSwitchTrackView) findViewById(R.id.sw_trk_camera_flip);

        mSwRowYawLock = (LinearLayout) findViewById(R.id.sw_row_yaw_lock);
        mSwTxtYawLock = (TextView) findViewById(R.id.sw_txt_yaw_lock);
        mSwTrkYawLock = (HudSwitchTrackView) findViewById(R.id.sw_trk_yaw_lock);

        mSwRowCarefree = (LinearLayout) findViewById(R.id.sw_row_carefree);
        mSwTxtCarefree = (TextView) findViewById(R.id.sw_txt_carefree);
        mSwTrkCarefree = (HudSwitchTrackView) findViewById(R.id.sw_trk_carefree);

        mSwRowRotationLock = (LinearLayout) findViewById(R.id.sw_row_rotation_lock);
        mSwTxtRotationLock = (TextView) findViewById(R.id.sw_txt_rotation_lock);
        mSwTrkRotationLock = (HudSwitchTrackView) findViewById(R.id.sw_trk_rotation_lock);

        mSwRowAutoLog = (LinearLayout) findViewById(R.id.sw_row_auto_log);
        mSwTxtAutoLog = (TextView) findViewById(R.id.sw_txt_auto_log);
        mSwTrkAutoLog = (HudSwitchTrackView) findViewById(R.id.sw_trk_auto_log);

        mSwRowPdcaLearning = (LinearLayout) findViewById(R.id.sw_row_pdca_learning);
        mSwTxtPdcaLearning = (TextView) findViewById(R.id.sw_txt_pdca_learning);
        mSwTrkPdcaLearning = (HudSwitchTrackView) findViewById(R.id.sw_trk_pdca_learning);

        mCameraFlipOptionsRow = (LinearLayout) findViewById(R.id.settings_camera_flip_options);
        mFlipOptHorizontal = (LinearLayout) findViewById(R.id.flip_opt_horizontal);
        mFlipChkHorizontal = (HudIconView) findViewById(R.id.flip_chk_horizontal);
        mFlipOptVertical = (LinearLayout) findViewById(R.id.flip_opt_vertical);
        mFlipChkVertical = (HudIconView) findViewById(R.id.flip_chk_vertical);
        if (mFlipChkHorizontal != null) mFlipChkHorizontal.setIconType(HudIconView.ICON_CHECKBOX);
        if (mFlipChkVertical != null) mFlipChkVertical.setIconType(HudIconView.ICON_CHECKBOX);

        mSettingsOrientationBtn = (TextView) findViewById(R.id.settings_orientation_btn);

        if (mSettingsOverlay != null) {
            mSettingsOverlay.setOnClickListener(v -> closeInAppSettingsModal());
        }
        View closeTop = findViewById(R.id.settings_close_top_btn);
        if (closeTop != null) closeTop.setOnClickListener(v -> closeInAppSettingsModal());
        View closeBottom = findViewById(R.id.settings_close_btn);
        if (closeBottom != null) closeBottom.setOnClickListener(v -> closeInAppSettingsModal());

        SeekBar.OnSeekBarChangeListener trimListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float deg = Controls.clampTrimDeg((progress - 50) / 10.0f);
                String label = String.format(Locale.US, "%+.1f°", deg);
                if (seekBar == mSettingsRollSeek && mSettingsRollVal != null) {
                    mSettingsRollVal.setText(label);
                } else if (seekBar == mSettingsPitchSeek && mSettingsPitchVal != null) {
                    mSettingsPitchVal.setText(label);
                }
                if (fromUser && !mUpdatingSettingsControls) {
                    String key = (seekBar == mSettingsRollSeek)
                            ? PreferencesActivity.KEY_PREF_ROLLTRIM
                            : PreferencesActivity.KEY_PREF_PITCHTRIM;
                    mPreferences.edit().putString(key, String.format(Locale.US, "%.1f", deg)).apply();
                    if (mControls != null) mControls.setControlConfig();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        if (mSettingsRollSeek != null) mSettingsRollSeek.setOnSeekBarChangeListener(trimListener);
        if (mSettingsPitchSeek != null) mSettingsPitchSeek.setOnSeekBarChangeListener(trimListener);

        if (mSwRowWidescreen != null) {
            mSwRowWidescreen.setOnClickListener(v -> {
                boolean next = !isUdpWidescreenEnabled();
                mPreferences.edit().putBoolean(PreferencesActivity.KEY_PREF_UDP_WIDESCREEN, next).apply();
                refreshSettingsModalFromPreferences();
                syncVideoConfigToDroneNow();
                setStatusBannerText(next
                        ? "已开启 App UDP 高清宽屏 (480×272 16:9)；实体遥控器连接自动保持 320×240"
                        : "已切换标准分辨率 (320×240 4:3)");
            });
        }
        if (mSwRowAdaptiveQs != null) {
            mSwRowAdaptiveQs.setOnClickListener(v -> {
                boolean next = !isAdaptiveQsEnabled();
                mPreferences.edit().putBoolean(PreferencesActivity.KEY_PREF_ADAPTIVE_QS, next).apply();
                refreshSettingsModalFromPreferences();
                syncVideoConfigToDroneNow();
                setStatusBannerText(next
                        ? "已开启自适应图传画质：信道通畅保持高清，干扰时自动稳帧"
                        : "已关闭自适应图传画质：已锁定最高清晰度");
            });
        }
        if (mSwRowVideoCover != null) {
            mSwRowVideoCover.setOnClickListener(v -> {
                boolean next = !isVideoCoverEnabled();
                mPreferences.edit().putBoolean(PreferencesActivity.KEY_PREF_VIDEO_COVER, next).apply();
                applyVideoFitState();
                refreshSettingsModalFromPreferences();
                setStatusBannerText(next ? "已开启横屏画面铺满全屏" : "已切换完整比例显示");
            });
        }
        if (mSwRowDetailDiag != null) {
            mSwRowDetailDiag.setOnClickListener(v -> {
                boolean next = !isShowDetailDiagEnabled();
                mPreferences.edit().putBoolean(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG, next).apply();
                refreshSettingsModalFromPreferences();
                updateHudModeAndHeightPill();
                syncPosHoldButtons();
            });
        }
        if (mSwRowCameraFlip != null) {
            mSwRowCameraFlip.setOnClickListener(v -> {
                boolean next = !mPreferences.getBoolean(
                        PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false);
                PreferencesActivity.setCameraFlipEnabledWithPersistedLogic(mPreferences, next);
                applyCameraFlipState();
                refreshSettingsModalFromPreferences();
            });
        }
        if (mFlipOptHorizontal != null) {
            mFlipOptHorizontal.setOnClickListener(v -> {
                boolean next = !mPreferences.getBoolean(
                        PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, true);
                mPreferences.edit()
                        .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, next)
                        .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_INITIALIZED, true)
                        .apply();
                applyCameraFlipState();
                refreshSettingsModalFromPreferences();
            });
        }
        if (mFlipOptVertical != null) {
            mFlipOptVertical.setOnClickListener(v -> {
                boolean next = !mPreferences.getBoolean(
                        PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, true);
                mPreferences.edit()
                        .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, next)
                        .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_INITIALIZED, true)
                        .apply();
                applyCameraFlipState();
                refreshSettingsModalFromPreferences();
            });
        }
        if (mSwRowYawLock != null) {
            mSwRowYawLock.setOnClickListener(v -> {
                boolean next = !mPreferences.getBoolean(PREF_YAW_LOCKED, true);
                applyFlightModeState(next ? false : mCarefreeMode, next);
                refreshSettingsModalFromPreferences();
            });
        }
        if (mSwRowCarefree != null) {
            mSwRowCarefree.setOnClickListener(v -> {
                if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    setStatusBannerText("定点模式下无需无头模式，已自动锁定关闭");
                    return;
                }
                boolean next = !mCarefreeMode;
                applyFlightModeState(next, next ? false : mPreferences.getBoolean(PREF_YAW_LOCKED, true));
                refreshSettingsModalFromPreferences();
            });
        }
        if (mSwRowRotationLock != null) {
            mSwRowRotationLock.setOnClickListener(v -> {
                if (mControls != null && mControls.isUseGyro()) {
                    showToastie("体感陀螺仪控制模式下需保持旋转锁定");
                    return;
                }
                boolean next = !mPreferences.getBoolean(
                        PreferencesActivity.KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, true);
                mPreferences.edit()
                        .putBoolean(PreferencesActivity.KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, next)
                        .apply();
                applyScreenOrientationPolicy(false);
                refreshSettingsModalFromPreferences();
                setStatusBannerText(next
                        ? "已开启防自动翻转锁定（仍可随时点右上角按钮手动切换横竖屏）"
                        : "已关闭旋转锁定，屏幕可随手机重力自由旋转");
            });
        }
        if (mSwRowAutoLog != null) {
            mSwRowAutoLog.setOnClickListener(v -> {
                boolean next = !isAutoSaveLogEnabled();
                mPreferences.edit().putBoolean(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG, next).apply();
                TinyDroneLog.setEnabled(MainActivity.this, next);
                if (!next && mPosHoldCsvLogger.isAutoLogging()) {
                    mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
                    mPosHoldCsvLogger.cancelLogging();
                }
                if (!next && flightDiagnostics != null && flightDiagnostics.isAlive()) {
                    flightDiagnostics.recording = false;
                }
                refreshSettingsModalFromPreferences();
                syncPosHoldButtons();
                setStatusBannerText(next
                        ? "已开启自动保存日志：App日志与飞行CSV均按时间戳保存至 Download"
                        : "已关闭自动保存日志（App运行日志与飞行CSV均停止写入）");
            });
        }
        if (mSwRowPdcaLearning != null) {
            mSwRowPdcaLearning.setOnClickListener(v -> {
                if (mCurrentFlightMode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    return;
                }
                boolean next = !isPdcaLearningEnabled();
                mPreferences.edit().putBoolean(PreferencesActivity.KEY_PREF_PDCA_LEARNING, next).apply();
                refreshSettingsModalFromPreferences();
                syncPdcaLearningToDrone();
                setStatusBannerText(next
                        ? "已开启优化悬停：定点悬停并正常落地后将自动优化补偿数据"
                        : "已关闭优化悬停：使用当前已保存的最优悬停补偿数据");
            });
        }

        if (mSettingsOrientationBtn != null) {
            mSettingsOrientationBtn.setOnClickListener(v -> toggleScreenOrientation());
        }
        View resetBtn = findViewById(R.id.settings_reset_btn);
        if (resetBtn != null) {
            resetBtn.setOnClickListener(v -> resetAllWebSyncedSettingsInPlace());
        }
        View fwUpdateBtn = findViewById(R.id.settings_fw_update_btn);
        if (fwUpdateBtn != null) {
            fwUpdateBtn.setOnClickListener(v -> openFirmwareUpdatePageSafe());
        }
        View advBtn = findViewById(R.id.settings_advanced_btn);
        if (advBtn != null) {
            advBtn.setOnClickListener(v -> {
                mResumeUdpAfterPreferences = mUdpConnected
                        && mPresenter != null && mPresenter.isUdpSession();
                closeInAppSettingsModal();
                Intent intent = new Intent(MainActivity.this, PreferencesActivity.class);
                startActivity(intent);
            });
        }
    }

    private void setSwitchVisual(HudSwitchTrackView track, TextView label, boolean checked, boolean enabled) {
        if (track != null) {
            track.setChecked(checked);
        }
        if (label != null) {
            label.setTextColor(checked ? 0xFF67EBA0 : 0xFFDCE5EC);
        }
        if (track != null && track.getParent() instanceof View) {
            View row = (View) track.getParent();
            row.setEnabled(enabled);
            row.setClickable(enabled);
            row.setAlpha(enabled ? 1.0f : 0.38f);
        }
    }

    private void refreshSettingsModalFromPreferences() {
        if (mPreferences == null) return;
        mUpdatingSettingsControls = true;
        try {
            String fwVer = mPreferences.getString(PreferencesActivity.KEY_RUNTIME_FIRMWARE_VERSION, "");
            if (mSettingsFwVersionValue != null) {
                mSettingsFwVersionValue.setText((fwVer != null && !fwVer.isEmpty()) ? fwVer : "--");
            }

            float rollDeg = parseTrimPref(PreferencesActivity.KEY_PREF_ROLLTRIM);
            float pitchDeg = parseTrimPref(PreferencesActivity.KEY_PREF_PITCHTRIM);
            if (mSettingsRollSeek != null) {
                mSettingsRollSeek.setProgress(Math.max(0, Math.min(100, Math.round((rollDeg + 5.0f) * 10.0f))));
            }
            if (mSettingsRollVal != null) {
                mSettingsRollVal.setText(String.format(Locale.US, "%+.1f°", rollDeg));
            }
            if (mSettingsPitchSeek != null) {
                mSettingsPitchSeek.setProgress(Math.max(0, Math.min(100, Math.round((pitchDeg + 5.0f) * 10.0f))));
            }
            if (mSettingsPitchVal != null) {
                mSettingsPitchVal.setText(String.format(Locale.US, "%+.1f°", pitchDeg));
            }

            boolean isPosHold = (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
            boolean flipOn = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false);
            boolean flipH = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, false);
            boolean flipV = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, false);
            boolean yawLock = !mCarefreeMode && mPreferences.getBoolean(PREF_YAW_LOCKED, true);
            boolean rotLock = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, true);

            setSwitchVisual(mSwTrkWidescreen, mSwTxtWidescreen, isUdpWidescreenEnabled(), true);
            setSwitchVisual(mSwTrkAdaptiveQs, mSwTxtAdaptiveQs, isAdaptiveQsEnabled(), true);
            setSwitchVisual(mSwTrkVideoCover, mSwTxtVideoCover, isVideoCoverEnabled(), true);
            setSwitchVisual(mSwTrkDetailDiag, mSwTxtDetailDiag, isShowDetailDiagEnabled(), true);
            setSwitchVisual(mSwTrkCameraFlip, mSwTxtCameraFlip, flipOn, true);
            setSwitchVisual(mSwTrkYawLock, mSwTxtYawLock, yawLock, true);
            setSwitchVisual(mSwTrkCarefree, mSwTxtCarefree, !isPosHold && mCarefreeMode, !isPosHold);
            setSwitchVisual(mSwTrkRotationLock, mSwTxtRotationLock, rotLock, true);
            setSwitchVisual(mSwTrkAutoLog, mSwTxtAutoLog, isAutoSaveLogEnabled(), true);
            setSwitchVisual(mSwTrkPdcaLearning, mSwTxtPdcaLearning,
                    isPosHold && isPdcaLearningEnabled(), isPosHold);

            if (mCameraFlipOptionsRow != null) {
                mCameraFlipOptionsRow.setVisibility(flipOn ? View.VISIBLE : View.GONE);
            }
            if (mFlipChkHorizontal != null) mFlipChkHorizontal.setCheckedState(flipH);
            if (mFlipOptHorizontal != null) {
                mFlipOptHorizontal.setBackgroundResource(
                        flipH ? R.drawable.hud_flip_opt_checked_bg : R.drawable.hud_flip_opt_bg);
            }
            if (mFlipChkVertical != null) mFlipChkVertical.setCheckedState(flipV);
            if (mFlipOptVertical != null) {
                mFlipOptVertical.setBackgroundResource(
                        flipV ? R.drawable.hud_flip_opt_checked_bg : R.drawable.hud_flip_opt_bg);
            }
            syncOrientationButtonsText();
            syncYawQuickButtonState();
        } finally {
            mUpdatingSettingsControls = false;
        }
    }

    private float parseTrimPref(String key) {
        try {
            return Controls.clampTrimDeg(Float.parseFloat(mPreferences.getString(key, "0.0")));
        } catch (Exception ignored) {
            return 0.0f;
        }
    }

    private void openInAppSettingsModal() {
        boolean idleActive = (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && mPosHoldArmedIdleMs > 0);
        boolean manualThrottleActive = !PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                && getCurrentStickThrust() >= 1000;
        if (mUdpConnected && (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND
                || idleActive || manualThrottleActive)) {
            showToastie("飞行或体检怠速中已锁定设置，请先落地停桨待命");
            return;
        }
        refreshSettingsModalFromPreferences();
        if (mSettingsOverlay != null) {
            mSettingsOverlay.setVisibility(View.VISIBLE);
        }
        if (mDroneWebClient != null) {
            mDroneWebClient.probeFeaturesAsync();
        }
    }

    private void closeInAppSettingsModal() {
        if (mSettingsOverlay != null) {
            mSettingsOverlay.setVisibility(View.GONE);
        }
        setHideyBar();
    }

    private void resetAllWebSyncedSettingsInPlace() {
        mPreferences.edit()
                .putString(PreferencesActivity.KEY_PREF_ROLLTRIM, "0.0")
                .putString(PreferencesActivity.KEY_PREF_PITCHTRIM, "0.0")
                .putBoolean(PREF_CAREFREE_MODE, false)
                .putBoolean(PREF_YAW_LOCKED, true)
                .putBoolean(PreferencesActivity.KEY_PREF_UDP_WIDESCREEN, true)
                .putBoolean(PreferencesActivity.KEY_PREF_ADAPTIVE_QS, true)
                .putBoolean(PreferencesActivity.KEY_PREF_VIDEO_COVER, true)
                .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false)
                .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, false)
                .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, false)
                .putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_INITIALIZED, false)
                .putBoolean(PreferencesActivity.KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, true)
                .putBoolean(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG, true)
                .putBoolean(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG, true)
                .putBoolean(PreferencesActivity.KEY_PREF_PDCA_LEARNING, false)
                .apply();
        if (mControls != null) mControls.setControlConfig();
        TinyDroneLog.setEnabled(this, true);
        applyFlightModeState(false, true);
        applyCameraFlipState();
        applyVideoFitState();
        applyScreenOrientationPolicy(false);
        refreshSettingsModalFromPreferences();
        syncVideoConfigToDroneNow();
        syncPdcaLearningToDrone();
        updateHudModeAndHeightPill();
        syncPosHoldButtons();
        setStatusBannerText("设置已恢复默认值");
    }

    private void openFirmwareUpdatePageSafe() {
        closeInAppSettingsModal();
        centerAssistedSticksImmediate();
        if (mPresenter != null) {
            mPresenter.disconnect();
        }
        try {
            String url = (mDroneWebClient != null)
                    ? mDroneWebClient.getFirmwareUpdateUrl()
                    : ("http://" + DroneWebClient.DEFAULT_HOST + "/update");
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            showToastie("请在浏览器访问 http://192.168.26.28/update");
        }
    }

    private void migrateWebSyncDefaultsIfNeeded() {
        SharedPreferences.Editor ed = mPreferences.edit();
        boolean changed = false;
        if (!mPreferences.getBoolean(PREF_WEB_SYNC_DEFAULTS_V3, false)) {
            if (!mPreferences.contains(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_AUTO_SAVE_LOG, true);
            }
            if (!mPreferences.contains(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_SHOW_DETAIL_DIAG, true);
            }
            if (!mPreferences.contains(PreferencesActivity.KEY_PREF_PDCA_LEARNING)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_PDCA_LEARNING, false);
            }
            migrateSingleTrimKey(ed, PreferencesActivity.KEY_PREF_ROLLTRIM);
            migrateSingleTrimKey(ed, PreferencesActivity.KEY_PREF_PITCHTRIM);
            ed.putBoolean(PREF_WEB_SYNC_DEFAULTS_V3, true);
            changed = true;
        }
        if (!mPreferences.getBoolean(PREF_WEB_SYNC_DEFAULTS_V4, false)) {
            if (!mPreferences.contains(PreferencesActivity.KEY_PREF_UDP_WIDESCREEN)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_UDP_WIDESCREEN, true);
            }
            if (!mPreferences.contains(PreferencesActivity.KEY_PREF_ADAPTIVE_QS)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_ADAPTIVE_QS, true);
            }
            if (!mPreferences.contains(PreferencesActivity.KEY_PREF_VIDEO_COVER)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_VIDEO_COVER, true);
            }
            ed.putBoolean(PREF_WEB_SYNC_DEFAULTS_V4, true);
            changed = true;
        }
        if (!mPreferences.getBoolean(PREF_XMODE_UNIFIED_MIGRATED_V1, false)) {
            ed.putBoolean(PreferencesActivity.KEY_PREF_XMODE, false);
            ed.putBoolean(PREF_XMODE_UNIFIED_MIGRATED_V1, true);
            changed = true;
        }
        if (!mPreferences.getBoolean(PREF_CAMERA_FLIP_MIGRATED_V2, false)) {
            if (mPreferences.getBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_ENABLED, false)) {
                ed.putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_INITIALIZED, true);
            } else {
                ed.putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, false);
                ed.putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, false);
                ed.putBoolean(PreferencesActivity.KEY_PREF_CAMERA_FLIP_INITIALIZED, false);
            }
            ed.putBoolean(PREF_CAMERA_FLIP_MIGRATED_V2, true);
            changed = true;
        }
        if (changed) {
            ed.apply();
        }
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
        mActionDock = (LinearLayout) findViewById(R.id.action_dock);
        mPhIdleBtn = (TextView) findViewById(R.id.ph_idle_btn);
        mPhTakeoffBtn = (TextView) findViewById(R.id.ph_takeoff_btn);
        mPhLandBtn = (TextView) findViewById(R.id.ph_land_btn);
        mPhEstopBtn = (TextView) findViewById(R.id.ph_estop_btn);
        mPosHoldStatusBanner = (TextView) findViewById(R.id.poshold_status_banner);

        if (mPhIdleBtn != null) mPhIdleBtn.setOnClickListener(v -> onPhIdleClicked());
        if (mPhTakeoffBtn != null) mPhTakeoffBtn.setOnClickListener(v -> onPhTakeoffClicked());
        if (mPhLandBtn != null) mPhLandBtn.setOnClickListener(v -> onPhLandClicked());
        if (mPhEstopBtn != null) mPhEstopBtn.setOnClickListener(v -> onPhEstopClicked());
    }

    private boolean isUdpWidescreenEnabled() {
        return mPreferences.getBoolean(PreferencesActivity.KEY_PREF_UDP_WIDESCREEN, true);
    }

    private boolean isAdaptiveQsEnabled() {
        return mPreferences.getBoolean(PreferencesActivity.KEY_PREF_ADAPTIVE_QS, true);
    }

    private boolean isVideoCoverEnabled() {
        return mPreferences.getBoolean(PreferencesActivity.KEY_PREF_VIDEO_COVER, true);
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

    private void syncVideoConfigToDroneNow() {
        boolean wide = isUdpWidescreenEnabled();
        boolean adaptive = isAdaptiveQsEnabled();
        if (mPresenter != null) {
            mPresenter.syncUdpVideoConfig(wide, adaptive);
        }
        if (mDroneWebClient != null) {
            mDroneWebClient.sendVideoConfigAsync(wide, adaptive);
        }
    }

    private int getCurrentStickThrust() {
        if (mController instanceof AbstractController) {
            return PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                    ? ((AbstractController) mController).getAssistedThrustAbsolute()
                    : Math.round(mController.getThrustAbsolute());
        }
        return PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                ? PosHoldTelemetry.ALT_HOLD_CENTER : 0;
    }

    private float getCurrentRawStickRoll() {
        if (mController instanceof AbstractController) {
            return ((AbstractController) mController).getRawStickRollDeg();
        }
        return 0.0f;
    }

    private float getCurrentRawStickPitch() {
        if (mController instanceof AbstractController) {
            // Match CommanderPacket wire polarity (-mPitch) and web_remote.html (forward = negative deg)
            float wirePitch = -((AbstractController) mController).getRawStickPitchDeg();
            return Math.abs(wirePitch) < 1e-4f ? 0.0f : wirePitch;
        }
        return 0.0f;
    }

    public boolean isFlightModeSyncedFromDrone() {
        return mFlightModeSyncedFromDrone;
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

    private void resetFlightHealthTracker() {
        mFlightLastSampleUptimeMs = 0L;
        mTakeoffPrevCmdRoll = Float.NaN;
        mTakeoffPrevCmdPitch = Float.NaN;
        mTakeoffPrevDRoll = 0.0f;
        mTakeoffPrevDPitch = 0.0f;
        mTakeoffStepCount = 0;
        mTakeoffFlipCount = 0;
        mTakeoffStepAbsSum = 0.0;
        mFlightTakeoffShudderDetected = false;
        mFlightPrevYawDeg = Float.NaN;
        mFlightYawStrainMs = 0L;
        mHoverCalmYawWeightedSum = 0.0;
        mHoverCalmDurationSec = 0.0;
        mHoverCalmSampleCount = 0;
        mFlightTightYawDir = 0;
        mHoverMildHintShown = false;
        mPostFlightYawAdvice = "";
    }

    private String updateFlightHealthTracker(PosHoldTelemetry data, int curThr) {
        if (data == null) return null;
        long dtMs = (mFlightLastSampleUptimeMs > 0L && data.uptimeMs > mFlightLastSampleUptimeMs)
                ? (data.uptimeMs - mFlightLastSampleUptimeMs) : 0L;
        mFlightLastSampleUptimeMs = data.uptimeMs;

        float yawRateDegS = 0.0f;
        if (!Float.isNaN(data.yaw) && !Float.isNaN(mFlightPrevYawDeg) && dtMs >= 20L && dtMs <= 500L) {
            float dy = data.yaw - mFlightPrevYawDeg;
            if (dy > 180.0f) dy -= 360.0f;
            if (dy < -180.0f) dy += 360.0f;
            yawRateDegS = dy / (dtMs * 0.001f);
        }
        if (!Float.isNaN(data.yaw) && data.uptimeMs > 0L) {
            mFlightPrevYawDeg = data.yaw;
        }

        double heightM = data.currentEstimatedHeightM();
        if (data.posholdPhase == PosHoldTelemetry.PHASE_TAKEOFF
                && heightM > 0.04 && heightM < 0.48
                && !Float.isNaN(data.cmdRoll) && !Float.isNaN(data.cmdPitch)) {
            if (!Float.isNaN(mTakeoffPrevCmdRoll) && dtMs >= 15L && dtMs <= 320L) {
                float dR = data.cmdRoll - mTakeoffPrevCmdRoll;
                float dP = data.cmdPitch - mTakeoffPrevCmdPitch;
                float stepMag = Math.max(Math.abs(dR), Math.abs(dP));
                mTakeoffStepAbsSum += stepMag;
                mTakeoffStepCount++;
                boolean flipped = (Math.abs(dR) > 4500.0f && dR * mTakeoffPrevDRoll < 0.0f)
                        || (Math.abs(dP) > 4500.0f && dP * mTakeoffPrevDPitch < 0.0f);
                if (flipped) {
                    mTakeoffFlipCount++;
                }
                mTakeoffPrevDRoll = dR;
                mTakeoffPrevDPitch = dP;
                if (mTakeoffStepCount >= 6) {
                    double meanStep = mTakeoffStepAbsSum / mTakeoffStepCount;
                    double flipRatio = (double) mTakeoffFlipCount / mTakeoffStepCount;
                    if (meanStep > 10500.0 && flipRatio >= 0.50) {
                        mFlightTakeoffShudderDetected = true;
                    }
                }
            }
            mTakeoffPrevCmdRoll = data.cmdRoll;
            mTakeoffPrevCmdPitch = data.cmdPitch;
        }

        if (data.posholdPhase == PosHoldTelemetry.PHASE_HOVER
                && heightM > 0.20
                && !Float.isNaN(data.cmdYaw)) {
            long stepMs = (dtMs >= 20L && dtMs <= 450L) ? dtMs : 80L;
            if (Math.abs(getCurrentStickYaw()) > 2.5f) {
                mFlightYawStrainMs = Math.max(0L, mFlightYawStrainMs - stepMs);
            } else {
                boolean strained = Math.abs(data.cmdYaw) >= 14500.0f
                        || (Math.abs(data.cmdYaw) >= 13200.0f && Math.abs(yawRateDegS) >= 14.0f);
                if (strained) {
                    mFlightYawStrainMs += stepMs;
                    if (mFlightYawStrainMs >= 1300L) {
                        mFlightTightYawDir = (data.cmdYaw > 0.0f) ? 1 : -1;
                        float rCmd = Float.isNaN(data.cmdRoll) ? 0.0f : data.cmdRoll;
                        float pCmd = Float.isNaN(data.cmdPitch) ? 0.0f : data.cmdPitch;
                        mPostFlightYawAdvice = PosHoldTelemetry.buildYawMotorAdvice(
                                data.cmdYaw, rCmd, pCmd, mLastMotorCheckFlags, true);
                        if (!mHoverMildHintShown) {
                            mHoverMildHintShown = true;
                            String hint = PosHoldTelemetry.buildYawMotorAdvice(
                                    data.cmdYaw, rCmd, pCmd, mLastMotorCheckFlags, false);
                            TinyDroneLog.write("MOTOR_DIAG", String.format(Locale.US,
                                    "%s | detail=%s (cmdYaw=%.0f yawRate=%.1f)",
                                    hint, mPostFlightYawAdvice, data.cmdYaw, yawRateDegS));
                            return hint;
                        }
                    }
                } else {
                    mFlightYawStrainMs = Math.max(0L, mFlightYawStrainMs - (stepMs / 2L));
                }
            }

            if (Math.abs(getCurrentStickYaw()) < 1.0f
                    && Math.abs(getCurrentRawStickRoll()) < 1.5f
                    && Math.abs(getCurrentRawStickPitch()) < 1.5f
                    && Math.abs(curThr - PosHoldTelemetry.ALT_HOLD_CENTER) <= 2500
                    && Math.abs(data.roll) < 4.5f
                    && Math.abs(data.pitch) < 4.5f
                    && (Float.isNaN(data.estVz) || Math.abs(data.estVz) < 0.16f)) {
                double dtSec = stepMs * 0.001;
                mHoverCalmYawWeightedSum += data.cmdYaw * dtSec;
                mHoverCalmDurationSec += dtSec;
                mHoverCalmSampleCount++;
                if (mHoverCalmDurationSec >= 2.0 && mHoverCalmSampleCount >= 6) {
                    double meanCmdYaw = mHoverCalmYawWeightedSum / mHoverCalmDurationSec;
                    if (Math.abs(meanCmdYaw) > 13200.0) {
                        mFlightTightYawDir = (meanCmdYaw > 0.0) ? 1 : -1;
                        float rCmd = Float.isNaN(data.cmdRoll) ? 0.0f : data.cmdRoll;
                        float pCmd = Float.isNaN(data.cmdPitch) ? 0.0f : data.cmdPitch;
                        if (mPostFlightYawAdvice.isEmpty()) {
                            mPostFlightYawAdvice = PosHoldTelemetry.buildYawMotorAdvice(
                                    (float) meanCmdYaw, rCmd, pCmd, mLastMotorCheckFlags, true);
                        }
                        if (!mHoverMildHintShown) {
                            mHoverMildHintShown = true;
                            String hint = PosHoldTelemetry.buildYawMotorAdvice(
                                    (float) meanCmdYaw, rCmd, pCmd, mLastMotorCheckFlags, false);
                            TinyDroneLog.write("MOTOR_DIAG", String.format(Locale.US,
                                    "%s | detail=%s (meanCmdYaw=%.0f)",
                                    hint, mPostFlightYawAdvice, meanCmdYaw));
                            return hint;
                        }
                    }
                }
            }
        }
        return null;
    }

    private String buildPostFlightInstallHint() {
        if (!mPostFlightYawAdvice.isEmpty() && mFlightTakeoffShudderDetected) {
            return mPostFlightYawAdvice + "；另起飞有高频抖动，请一并检查电机胶圈/脚座锁扣";
        }
        if (!mPostFlightYawAdvice.isEmpty()) {
            return mPostFlightYawAdvice;
        }
        if (mFlightTakeoffShudderDetected) {
            return "提示：起飞段有高频抖动，建议检查电机胶圈/脚座锁扣或点「体检」排查";
        }
        return "";
    }

    private void onPhIdleClicked() {
        if (!mUdpConnected || !mControlReady) {
            return;
        }
        if (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND) return;
        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        boolean wasIdle = mPosHoldArmedIdleMs > 0;
        if (!assisted && !wasIdle && getCurrentStickThrust() >= 1000) {
            setStatusBannerText("请先将油门杆拉回最低再点击体检");
            return;
        }
        clearPosHoldEstopConfirm();
        mUiHandler.removeCallbacks(mMotorCheckEarlyFetchRunnable);
        mUiHandler.removeCallbacks(mMotorCheckFallbackFetchRunnable);
        if (!wasIdle) {
            mLastMotorCheckSummary = "";
        }
        centerAssistedSticksImmediate();
        mPosHoldCsvLogger.appendEventIfLogging(
                mLastPosHoldTelemetry, wasIdle ? "cmd_idle_stop" : "cmd_arm_idle",
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        setStatusBannerText(wasIdle
                ? "已发送停桨指令"
                : (assisted
                ? "正在体检M1~M4并进入怠速：可随时点起飞或停桨"
                : "正在体检M1~M4并进入怠速：推油门即可手动接管，或再点停桨"));
        if (mDroneWebClient != null) {
            mDroneWebClient.sendPosHoldCommandAsync(PosHoldTelemetry.CMD_ARM_IDLE,
                    () -> runOnUiThread(() -> setStatusBannerText("电机体检指令发送失败")));
        }
        if (!wasIdle) {
            mUiHandler.postDelayed(mMotorCheckEarlyFetchRunnable, 220L);
            mUiHandler.postDelayed(mMotorCheckFallbackFetchRunnable, 1800L);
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
        if (!mUdpConnected) {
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
        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        double curHeightM = mLastPosHoldTelemetry != null
                ? mLastPosHoldTelemetry.currentEstimatedHeightM() : 0.0;
        boolean lowOrGround = assisted
                ? (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND
                        || mPosHoldPhase == PosHoldTelemetry.PHASE_SPINUP
                        || curHeightM < 0.25)
                : (getCurrentStickThrust() < 1000 || curHeightM < 0.25);
        if (lowOrGround) {
            triggerImmediateEstop();
            return;
        }
        if (!mPosHoldEstopArmed) {
            mPosHoldEstopArmed = true;
            if (mPhEstopBtn != null) {
                mPhEstopBtn.setBackgroundResource(R.drawable.hud_action_estop_armed_bg);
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
            mPhEstopBtn.setBackgroundResource(R.drawable.hud_action_estop_bg);
            mPhEstopBtn.setTextColor(Color.parseColor("#FF6961"));
            mPhEstopBtn.setText(mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP
                    ? R.string.poshold_btn_estop_clear : R.string.poshold_btn_estop);
        }
    }

    private void syncPdcaLearningToDrone() {
        boolean enabled = isPdcaLearningEnabled();
        if (mDroneWebClient != null) {
            mDroneWebClient.setDesiredPdcaLearning(enabled);
        }
        if (mCurrentFlightMode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD || mDroneWebClient == null) {
            return;
        }
        int cmd = enabled
                ? PosHoldTelemetry.CMD_PDCA_LEARN_ON
                : PosHoldTelemetry.CMD_PDCA_LEARN_OFF;
        mDroneWebClient.sendPosHoldCommandAsync(cmd, null);
    }

    private void finishAndNotifyAutoLog(String finalEvent) {
        mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
        mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
        if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(false);
        String savedPath = mPosHoldCsvLogger.finishAndSave(
                this, mLastPosHoldTelemetry, finalEvent,
                getCurrentStickThrust(), getCurrentRawStickRoll(),
                getCurrentRawStickPitch(), getCurrentStickYaw());
        if (savedPath != null) {
            String msg = "飞行日志已自动保存至 " + savedPath;
            setStatusBannerText(msg);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        }
    }

    private void setStatusBannerText(String text) {
        mUiHandler.removeCallbacks(mStatusAutoDimRunnable);
        if (mPosHoldStatusBanner == null) return;
        if (text == null || text.trim().isEmpty()) {
            mPosHoldStatusBanner.setVisibility(View.GONE);
            return;
        }
        String trimmed = text.trim();
        mPosHoldStatusBanner.setText(trimmed);
        boolean isError = trimmed.contains("MPU6050")
                || trimmed.contains("陀螺仪未完成")
                || trimmed.contains("体检失败")
                || trimmed.contains("体检异常")
                || trimmed.contains("阻断")
                || trimmed.contains("急停")
                || trimmed.contains("失败")
                || trimmed.contains("异常")
                || trimmed.contains("过低")
                || trimmed.contains("无响应")
                || trimmed.contains("超时");
        mPosHoldStatusBanner.setTextColor(isError ? 0xFFFF8A8A : 0xEBFFFFFF);
        mPosHoldStatusBanner.setVisibility(View.VISIBLE);

        boolean keepPinned = isError
                || trimmed.contains("警告")
                || trimmed.contains("重连")
                || trimmed.contains("缓降")
                || trimmed.contains("日志已自动保存");
        if (!keepPinned && mUdpConnected) {
            mUiHandler.postDelayed(mStatusAutoDimRunnable, 3800L);
        }
    }

    private void updateHudModeAndHeightPill() {
        if (mHudModeLabel == null) return;
        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        int curThr = getCurrentStickThrust();
        if (mUdpConnected && mLastPosHoldTelemetry != null) {
            mHudModeLabel.setText(mLastPosHoldTelemetry.formatHudModeLabel(curThr));
        } else if (!assisted) {
            mHudModeLabel.setText(mUdpConnected ? (curThr >= 1000 ? "自稳手动" : "自稳待命") : "手动待命");
        } else {
            mHudModeLabel.setText(mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD
                    ? "定点待命" : "定高待命");
        }

        boolean validH = !Float.isNaN(mLatestRelativeHeightM) && !Float.isInfinite(mLatestRelativeHeightM);
        boolean showH = false;
        if (mUdpConnected && validH) {
            if (!assisted) {
                showH = (mLatestRelativeHeightM > 0.05f) || isShowDetailDiagEnabled();
            } else {
                showH = (mPosHoldPhase >= PosHoldTelemetry.PHASE_TAKEOFF
                        && mPosHoldPhase <= PosHoldTelemetry.PHASE_LANDING)
                        || isShowDetailDiagEnabled();
            }
        }
        if (mHudRelativeHeight != null && validH) {
            mHudRelativeHeight.setText(String.format(Locale.US, "%.2fm", Math.max(0.0f, mLatestRelativeHeightM)));
        }
        if (mHudHeightSep != null) {
            mHudHeightSep.setVisibility(showH ? View.VISIBLE : View.GONE);
        }
        if (mHudRelativeHeight != null) {
            mHudRelativeHeight.setVisibility(showH ? View.VISIBLE : View.GONE);
        }
    }

    private void handleDroneFeatures(PosHoldTelemetry.FeaturesInfo features) {
        if (features == null) return;
        SharedPreferences.Editor ed = mPreferences.edit();
        if (features.version != null && !features.version.isEmpty()) {
            ed.putString(PreferencesActivity.KEY_RUNTIME_FIRMWARE_VERSION, features.version);
            if (mSettingsFwVersionValue != null) {
                mSettingsFwVersionValue.setText(features.version);
            }
        }
        if (features.altSensorCfg >= 1 && features.altSensorCfg <= 3) {
            mCurrentAltSensorCfg = features.altSensorCfg;
        }
        if (features.flightMode >= 0 && (!mUdpConnected || mLastFullTelemetryAtMs == 0L)) {
            ed.putInt(PreferencesActivity.KEY_RUNTIME_FLIGHT_MODE, features.flightMode);
            applyDetectedFlightMode(features.flightMode);
            if (!mUdpConnected && PosHoldTelemetry.isAssistedMode(features.flightMode)) {
                if (features.flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    setStatusBannerText("定点模式已就绪：点击右上角连接后可点体检或起飞");
                } else {
                    setStatusBannerText("定高模式("
                            + PosHoldTelemetry.altSensorFullTag(mCurrentAltSensorCfg)
                            + ")已就绪：点击右上角连接后可点体检或起飞");
                }
            }
        }
        ed.apply();
        if (mSettingsOverlay != null && mSettingsOverlay.getVisibility() == View.VISIBLE) {
            refreshSettingsModalFromPreferences();
        }
    }

    private void applyDetectedFlightMode(int newMode) {
        int prevMode = mCurrentFlightMode;
        mCurrentFlightMode = newMode;
        mFlightModeSyncedFromDrone = true;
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
                    setStatusBannerText("定点待命：可点体检检测电机，或直接点击起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                } else {
                    setStatusBannerText("定高待命("
                            + PosHoldTelemetry.altSensorFullTag(mCurrentAltSensorCfg)
                            + ")：可点体检检测电机，或直接点击起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                }
            }
            if (mSettingsOverlay != null && mSettingsOverlay.getVisibility() == View.VISIBLE) {
                refreshSettingsModalFromPreferences();
            }
        }
        updateHudModeAndHeightPill();
        syncPosHoldButtons();
    }

    private void handleFullPosHoldTelemetry(PosHoldTelemetry data) {
        if (data == null) return;
        mLastFullTelemetryAtMs = SystemClock.elapsedRealtime();
        mLastPosHoldTelemetry = data;
        mLatestRelativeHeightM = data.relativeHeight;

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
        int prevReason = mPosHoldReason;
        mPosHoldPhase = data.posholdPhase;
        mPosHoldReason = data.posholdReason;
        mPosHoldArmedIdleMs = (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND)
                ? Math.max(0, data.armedIdleMs) : 0;

        if (prevPhase == PosHoldTelemetry.PHASE_GROUND
                && (mPosHoldPhase == PosHoldTelemetry.PHASE_SPINUP
                || mPosHoldPhase == PosHoldTelemetry.PHASE_TAKEOFF)) {
            mUiHandler.removeCallbacks(mMotorCheckEarlyFetchRunnable);
            mUiHandler.removeCallbacks(mMotorCheckFallbackFetchRunnable);
            resetFlightHealthTracker();
        }

        applyDetectedFlightMode(data.flightMode);
        if (mControls != null) {
            mControls.setRuntimeFlightState(mCurrentFlightMode, mPosHoldPhase);
        }
        updateHudModeAndHeightPill();

        boolean assisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        boolean shownMotorCheckThisTick = false;
        if (data.hasCompletedMotorCheck() && data.mcSeq != mLastShownMcSeq) {
            mLastShownMcSeq = data.mcSeq;
            mLastMotorCheckFlags = data.mcFlags;
            mLastMotorCheckSummary = data.formatMotorCheckSummary();
            TinyDroneLog.write("MOTOR_CHECK", mLastMotorCheckSummary);
            if (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
                setStatusBannerText(mLastMotorCheckSummary);
                shownMotorCheckThisTick = true;
            }
        }
        if (!assisted) {
            if (mFlightDataView != null) mFlightDataView.setAltitudeHoldState(-1);
            syncPosHoldButtons();
            if (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && mPosHoldReason == 18) {
                setStatusBannerText("体检失败：" + PosHoldTelemetry.reasonLabel(18));
            } else if (prevReason == 18 && mPosHoldReason == 0
                    && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
                setStatusBannerText("陀螺仪校准已完成，可点体检检测电机");
            } else if (!shownMotorCheckThisTick) {
                if (prevIdleMs > 0 && mPosHoldArmedIdleMs == 0
                        && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
                    setStatusBannerText(!mLastMotorCheckSummary.isEmpty()
                            ? (mLastMotorCheckSummary + " · 已停桨待命")
                            : "电机体检怠速已结束，当前处于自稳待命");
                } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP
                        && prevPhase != PosHoldTelemetry.PHASE_ESTOP) {
                    setStatusBannerText("急停已锁定：请确认安全后点击解除急停");
                }
            }
            updateFlightData();
            return;
        }

        int curThr = getCurrentStickThrust();
        String liveMildFlightHint = updateFlightHealthTracker(data, curThr);
        String landingInstallHint = (prevPhase != PosHoldTelemetry.PHASE_GROUND
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND
                && mPosHoldReason == 12) ? buildPostFlightInstallHint() : "";
        if (!landingInstallHint.isEmpty()) {
            TinyDroneLog.write("FLIGHT_HINT", landingInstallHint);
        }
        if (mFlightDataView != null) {
            mFlightDataView.setAltitudeHoldCustomText(
                    data.formatAltitudeBadge(mCurrentAltSensorCfg, curThr));
        }

        if (!mPosHoldCsvLogger.isAutoLogging()
                && isAutoSaveLogEnabled()
                && prevPhase == PosHoldTelemetry.PHASE_GROUND
                && mPosHoldPhase >= PosHoldTelemetry.PHASE_SPINUP
                && mPosHoldPhase <= PosHoldTelemetry.PHASE_HOVER) {
            mPosHoldCsvLogger.startAutoTakeoffSession(
                    this, data, curThr,
                    getCurrentRawStickRoll(), getCurrentRawStickPitch(), getCurrentStickYaw());
            if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(true);
        }

        boolean justSavedAutoLog = false;
        if (mPosHoldCsvLogger.isAutoLogging()) {
            if (mPosHoldPhase >= PosHoldTelemetry.PHASE_SPINUP
                    && mPosHoldPhase <= PosHoldTelemetry.PHASE_LANDING) {
                mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
            }
            String savedPath = mPosHoldCsvLogger.onTelemetrySample(
                    this, data, curThr,
                    getCurrentRawStickRoll(), getCurrentRawStickPitch(), getCurrentStickYaw());
            if (savedPath != null) {
                justSavedAutoLog = true;
                mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
                mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
                if (mDroneWebClient != null) mDroneWebClient.setFastLoggingPoll(false);
                String bannerMsg;
                if (mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP) {
                    bannerMsg = "急停已锁定 · 日志已自动保存至 " + savedPath;
                } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && mPosHoldReason == 12) {
                    bannerMsg = "已平稳着陆停桨 · 日志已自动保存至 " + savedPath
                            + (landingInstallHint.isEmpty() ? "" : (" · " + landingInstallHint));
                } else {
                    bannerMsg = "飞行日志已自动保存至 " + savedPath;
                }
                setStatusBannerText(bannerMsg);
                Toast.makeText(this, "飞行日志已自动保存至 " + savedPath, Toast.LENGTH_LONG).show();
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

        if (!justSavedAutoLog && !shownMotorCheckThisTick
                && prevIdleMs > 0 && mPosHoldArmedIdleMs == 0
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && reasonText.isEmpty()) {
            setStatusBannerText(!mLastMotorCheckSummary.isEmpty()
                    ? (mLastMotorCheckSummary + " · 已停桨待命")
                    : ("电机体检与怠速已结束，当前处于" + shortName + "待命"));
        }
        if (!justSavedAutoLog && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && mPosHoldReason == 18) {
            setStatusBannerText("体检失败：" + reasonText);
        } else if (!justSavedAutoLog && prevReason == 18 && mPosHoldReason == 0
                && mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND) {
            setStatusBannerText("陀螺仪校准已完成，当前处于" + shortName + "待命");
        } else if (!justSavedAutoLog && !shownMotorCheckThisTick && !mPosHoldEstopArmed
                && (!mPosHoldCsvLogger.isSavedCurrentSession()
                || prevPhase != mPosHoldPhase
                || (!isPosHold && mPosHoldReason == 17)
                || liveMildFlightHint != null)) {
            if (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && !reasonText.isEmpty()) {
                if (mPosHoldReason != 12 || prevPhase != PosHoldTelemetry.PHASE_GROUND) {
                    if (mPosHoldReason == 12) {
                        setStatusBannerText(reasonText
                                + (landingInstallHint.isEmpty() ? "" : (" · " + landingInstallHint)));
                    } else {
                        setStatusBannerText(shortName + "阻断：" + reasonText);
                    }
                }
            } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP) {
                setStatusBannerText("急停已锁定：请确认安全后点击解除急停");
            } else if (mPosHoldPhase == PosHoldTelemetry.PHASE_HOVER) {
                if (!isPosHold && mPosHoldReason == 17) {
                    setStatusBannerText(reasonText);
                } else if (liveMildFlightHint != null) {
                    setStatusBannerText(liveMildFlightHint);
                } else if (prevPhase != PosHoldTelemetry.PHASE_HOVER) {
                    setStatusBannerText(isPosHold
                            ? "定点悬停中：左杆松手定高，右杆松手锁位，可随时点降落"
                            : "定高悬停中：左杆松手定高，右杆控姿态与方向，可随时点降落");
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
            long age = SystemClock.elapsedRealtime() - mLastFullTelemetryAtMs;
            if (mLastFullTelemetryAtMs == 0L || age > 1200L) {
                applyDetectedFlightMode(flightMode);
                if (PosHoldTelemetry.isAssistedMode(flightMode) && mHudModeLabel != null) {
                    String prefix = (flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) ? "定点" : "定高";
                    mHudModeLabel.setText(ridOperationState == 0x02 ? (prefix + "悬停") : (prefix + "待命"));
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
                mVideoLiveUiShown.set(false);
                startVideoStatsTicker();
                if (mDroneWebClient != null) {
                    mDroneWebClient.setUdpLinkActive(true);
                    mDroneWebClient.setDesiredVideoConfig(isUdpWidescreenEnabled(), isAdaptiveQsEnabled());
                    mDroneWebClient.setDesiredPdcaLearning(isPdcaLearningEnabled());
                    mDroneWebClient.setKnownFlightMode(mCurrentFlightMode);
                    mDroneWebClient.start();
                }
                syncVideoConfigToDroneNow();
                if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
                    syncPdcaLearningToDrone();
                    setStatusBannerText("定点就绪：可点体检检测电机，或直接点起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                } else if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_ALTHOLD) {
                    setStatusBannerText("定高就绪("
                            + PosHoldTelemetry.altSensorFullTag(mCurrentAltSensorCfg)
                            + ")：可点体检检测电机，或直接点起飞"
                            + (isAutoSaveLogEnabled() ? "（自动保存日志）" : ""));
                } else {
                    setStatusBannerText("自稳就绪：油门归零时可点体检检测电机，或推油门起飞");
                }
            } else {
                mControlReady = false;
                mFlightModeSyncedFromDrone = false;
                mVideoLiveUiShown.set(false);
                stopVideoStatsTicker();
                if (mPosHoldCsvLogger.isAutoLogging() && !mPosHoldCsvLogger.isSavedCurrentSession()
                        && mPosHoldCsvLogger.getRecordedRowCount() > 0) {
                    finishAndNotifyAutoLog("auto_save_disconnect");
                }
                mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
                mUiHandler.removeCallbacks(mTakeoffFastRetryRunnable);
                mUiHandler.removeCallbacks(mMotorCheckEarlyFetchRunnable);
                mUiHandler.removeCallbacks(mMotorCheckFallbackFetchRunnable);
                if (mDroneWebClient != null) {
                    mDroneWebClient.setUdpLinkActive(false);
                    mDroneWebClient.setFastLoggingPoll(false);
                    mDroneWebClient.stop();
                }
                mPosHoldPhase = PosHoldTelemetry.PHASE_GROUND;
                mPosHoldArmedIdleMs = 0;
                mLatestRelativeHeightM = Float.NaN;
                mLastPosHoldTelemetry = null;
                clearPosHoldEstopConfirm();
                if (mVideoView != null) {
                    mVideoView.clearVideoStage();
                }
                if (mVideoStatusView != null) {
                    mVideoStatusView.setText(R.string.video_waiting);
                    mVideoStatusView.setVisibility(View.VISIBLE);
                }
                if (!mPosHoldCsvLogger.isSavedCurrentSession()) {
                    setStatusBannerText(null);
                }
            }
            updateHudModeAndHeightPill();
            syncPosHoldButtons();
            applyResponsiveLayoutForOrientation();
        });
    }

    public void onControlLinkReady() {
        runOnUiThread(() -> {
            mControlReady = true;
            if (mPresenter == null || !mPresenter.isUdpSession()) {
                syncVideoConfigToDroneNow();
            }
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
            mLatestRelativeHeightM = Float.NaN;
            clearPosHoldEstopConfirm();
            if (mFlightDataView != null) {
                mFlightDataView.setAltitudeHoldState(-1);
                mFlightDataView.setRidOperationState(0x00);
                mFlightDataView.updateRelativeHeight(Float.NaN);
            }
            updateHudModeAndHeightPill();
            syncPosHoldButtons();
        });
    }

    private void syncPosHoldButtons() {
        boolean isPosHold = (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
        boolean isAssisted = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode);
        boolean idleActive = (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND && mPosHoldArmedIdleMs > 0);
        boolean manualThrottleActive = !isAssisted && getCurrentStickThrust() >= 1000;

        if (mActionDock != null) {
            mActionDock.setVisibility(View.VISIBLE);
        }
        if (mPhTakeoffBtn != null) {
            mPhTakeoffBtn.setVisibility(isAssisted ? View.VISIBLE : View.GONE);
        }
        if (mPhLandBtn != null) {
            mPhLandBtn.setVisibility(isAssisted ? View.VISIBLE : View.GONE);
        }
        if (mPosHoldDiagView != null) {
            boolean showDiag = isAssisted && mUdpConnected && isShowDetailDiagEnabled();
            mPosHoldDiagView.setVisibility(showDiag ? View.VISIBLE : View.GONE);
        }

        if (mSettingsCircleBtn != null) {
            boolean lockSettings = mUdpConnected
                    && (mPosHoldPhase != PosHoldTelemetry.PHASE_GROUND || idleActive || manualThrottleActive);
            mSettingsCircleBtn.setEnabled(!lockSettings);
            mSettingsCircleBtn.setAlpha(lockSettings ? 0.38f : 1.0f);
            if (lockSettings && mSettingsOverlay != null && mSettingsOverlay.getVisibility() == View.VISIBLE) {
                closeInAppSettingsModal();
            }
        }

        if (isPosHold && mCarefreeMode) {
            setCarefreeMode(false);
        }

        applyStatusBannerVerticalMargin();

        boolean ready = mUdpConnected && mControlReady;
        if (mPhIdleBtn != null) {
            boolean en = ready && (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND)
                    && (isAssisted || idleActive || !manualThrottleActive);
            mPhIdleBtn.setEnabled(en);
            mPhIdleBtn.setAlpha(en ? 1.0f : 0.40f);
            if (idleActive) {
                int remainSec = Math.max(1, Math.min(7, (int) Math.ceil(mPosHoldArmedIdleMs / 1000.0)));
                mPhIdleBtn.setText("停桨(" + remainSec + "s)");
                mPhIdleBtn.setBackgroundResource(R.drawable.hud_action_idle_active_bg);
                mPhIdleBtn.setTextColor(Color.WHITE);
            } else {
                mPhIdleBtn.setText(R.string.poshold_btn_idle);
                mPhIdleBtn.setBackgroundResource(R.drawable.hud_action_idle_bg);
                mPhIdleBtn.setTextColor(Color.parseColor("#FFE29A"));
            }
        }
        if (isAssisted && mPhTakeoffBtn != null) {
            boolean en = ready && (mPosHoldPhase == PosHoldTelemetry.PHASE_GROUND);
            mPhTakeoffBtn.setEnabled(en);
            mPhTakeoffBtn.setAlpha(en ? 1.0f : 0.40f);
        }
        if (isAssisted && mPhLandBtn != null) {
            boolean en = ready && (mPosHoldPhase != PosHoldTelemetry.PHASE_ESTOP);
            mPhLandBtn.setEnabled(en);
            mPhLandBtn.setAlpha(en ? 1.0f : 0.40f);
        }
        if (mPhEstopBtn != null) {
            mPhEstopBtn.setEnabled(ready);
            mPhEstopBtn.setAlpha(ready ? 1.0f : 0.40f);
            if (!mPosHoldEstopArmed) {
                mPhEstopBtn.setText(mPosHoldPhase == PosHoldTelemetry.PHASE_ESTOP
                        ? R.string.poshold_btn_estop_clear : R.string.poshold_btn_estop);
            }
        }
    }

    private boolean isCurrentlyPortrait() {
        Configuration cfg = getResources().getConfiguration();
        if (cfg != null && cfg.orientation == Configuration.ORIENTATION_PORTRAIT) {
            return true;
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return dm.heightPixels > dm.widthPixels;
    }

    private void toggleScreenOrientation() {
        mDesiredPortraitMode = !isCurrentlyPortrait();
        applyScreenOrientationPolicy(true);
        setStatusBannerText(mDesiredPortraitMode ? "已切换为竖屏模式" : "已切换为横屏模式");
    }

    private void applyScreenOrientationPolicy(boolean fromManualToggle) {
        boolean lock = mPreferences.getBoolean(
                PreferencesActivity.KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, true);
        if (mDesiredPortraitMode) {
            if (lock) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            } else if (fromManualToggle) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER);
            }
        } else {
            int rotation = getWindowManager().getDefaultDisplay().getRotation();
            if (lock) {
                if (rotation == Surface.ROTATION_270) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE);
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                }
            } else if (fromManualToggle) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER);
            }
        }
        syncOrientationButtonsText();
    }

    private void syncOrientationButtonsText() {
        boolean portrait = isCurrentlyPortrait();
        if (mOrientationQuickLabel != null) {
            mOrientationQuickLabel.setText(portrait
                    ? R.string.hud_orientation_landscape
                    : R.string.hud_orientation_portrait);
            mOrientationQuickLabel.setVisibility(portrait ? View.GONE : View.VISIBLE);
        }
        if (mSettingsOrientationBtn != null) {
            mSettingsOrientationBtn.setText(portrait
                    ? R.string.hud_settings_switch_landscape
                    : R.string.hud_settings_switch_portrait);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void applyStatusBannerVerticalMargin() {
        if (mPosHoldStatusBanner == null) return;
        ViewGroup.LayoutParams rawLp = mPosHoldStatusBanner.getLayoutParams();
        if (!(rawLp instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) rawLp;
        boolean portrait = isCurrentlyPortrait();
        boolean dockVisible = (mActionDock != null && mActionDock.getVisibility() == View.VISIBLE);
        if (portrait) {
            lp.bottomMargin = dp(dockVisible ? 242f : 200f);
        } else {
            lp.bottomMargin = dp(dockVisible ? 58f : 16f);
        }
        mPosHoldStatusBanner.setLayoutParams(lp);
    }

    private boolean isYawCurrentlyLocked() {
        return !mCarefreeMode && mPreferences != null
                && mPreferences.getBoolean(PREF_YAW_LOCKED, true);
    }

    private void toggleYawQuickFromHud() {
        boolean nextLocked = !isYawCurrentlyLocked();
        applyFlightModeState(nextLocked ? false : mCarefreeMode, nextLocked);
        refreshSettingsModalFromPreferences();
        TinyDroneLog.write("CONTROL", nextLocked ? "YAW locked via HUD" : "YAW enabled via HUD");
        if (!nextLocked) {
            boolean assistedNotHover = PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)
                    && mPosHoldPhase != PosHoldTelemetry.PHASE_HOVER;
            setStatusBannerText(assistedNotHover
                    ? "已使能 YAW（悬停后摇杆左右可转向）"
                    : "已使能 YAW 转向");
        } else {
            setStatusBannerText("已锁定 YAW 转向");
        }
    }

    private void syncYawQuickButtonState() {
        boolean yawEnabled = !isYawCurrentlyLocked();
        if (mYawQuickBtn != null) {
            mYawQuickBtn.setBackgroundResource(yawEnabled
                    ? R.drawable.hud_pill_connected_bg
                    : R.drawable.hud_pill_bg);
        }
        if (mYawQuickIcon != null) {
            mYawQuickIcon.setIconColor(yawEnabled ? 0xFF5EE6B5 : 0xD9FFFFFF);
            mYawQuickIcon.setVisibility(isCurrentlyPortrait() ? View.GONE : View.VISIBLE);
        }
        if (mYawQuickLabel != null) {
            mYawQuickLabel.setText(yawEnabled ? R.string.hud_yaw_enabled : R.string.hud_yaw_locked);
            mYawQuickLabel.setTextColor(yawEnabled ? 0xFF7EF2C4 : 0xF2FFFFFF);
        }
    }

    private void updateStickAxisLabels() {
        if (mStickLeftLabel == null || mStickRightLabel == null || mPreferences == null) return;
        int mode = 2;
        try {
            mode = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MODE, "2"));
        } catch (Exception ignored) {
        }
        // Mode 1: L(前后/转向) R(升降/左右) | Mode 2 (default): L(升降/转向) R(前后/左右)
        // Mode 3: L(前后/左右) R(升降/转向) | Mode 4: L(升降/左右) R(前后/转向)
        switch (mode) {
            case 1:
                mStickLeftLabel.setText("前后 / 转向");
                mStickRightLabel.setText("升降 / 左右");
                break;
            case 3:
                mStickLeftLabel.setText("前后 / 左右");
                mStickRightLabel.setText("升降 / 转向");
                break;
            case 4:
                mStickLeftLabel.setText("升降 / 左右");
                mStickRightLabel.setText("前后 / 转向");
                break;
            case 2:
            default:
                mStickLeftLabel.setText("升降 / 转向");
                mStickRightLabel.setText("前后 / 左右");
                break;
        }
        boolean locked = isYawCurrentlyLocked();
        boolean yawOnRightStick = (mode == 3 || mode == 4);
        if (mJoystickViewLeft != null) {
            mJoystickViewLeft.setHorizontalLocked(!yawOnRightStick && locked);
        }
        if (mJoystickViewRight != null) {
            mJoystickViewRight.setHorizontalLocked(yawOnRightStick && locked);
        }
    }

    private void applyResponsiveLayoutForOrientation() {
        boolean portrait = isCurrentlyPortrait();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = Math.max(1, dm.widthPixels);
        int screenH = Math.max(1, dm.heightPixels);

        if (mVideoView != null) {
            mVideoView.setPortraitMode(portrait);
        }
        if (mConnectLinkIcon != null) {
            mConnectLinkIcon.setVisibility(portrait ? View.GONE : View.VISIBLE);
        }
        if (mConnectPillBtn != null) {
            int cp = dp(portrait ? 9f : 13f);
            mConnectPillBtn.setPadding(cp, 0, cp, 0);
        }
        if (mBatteryPill != null) {
            int bp = dp(portrait ? 9f : 12f);
            mBatteryPill.setPadding(bp, 0, bp, 0);
        }
        if (mYawQuickBtn != null) {
            int yp = dp(portrait ? 8f : 11f);
            mYawQuickBtn.setPadding(yp, 0, yp, 0);
        }
        syncOrientationButtonsText();
        syncYawQuickButtonState();

        if (mHudTopBar != null) {
            int basePadH = dp(portrait ? 10f : 14f);
            int basePadTop = dp(10f);
            mHudTopBar.setPadding(
                    Math.max(basePadH, mSafeInsetLeftPx + dp(6f)),
                    Math.max(basePadTop, mSafeInsetTopPx + dp(4f)),
                    Math.max(basePadH, mSafeInsetRightPx + dp(6f)),
                    0);
        }

        int stickPx;
        if (portrait) {
            stickPx = Math.max(dp(124f), Math.min(dp(158f), Math.round(screenW * 0.37f)));
        } else {
            int cand = Math.min(Math.round(screenW * 0.215f), Math.round(screenH * 0.41f));
            stickPx = Math.max(dp(132f), Math.min(dp(202f), cand));
        }

        if (mJoystickViewLeft != null) {
            ViewGroup.LayoutParams lp = mJoystickViewLeft.getLayoutParams();
            lp.width = stickPx;
            lp.height = stickPx;
            mJoystickViewLeft.setLayoutParams(lp);
        }
        if (mJoystickViewRight != null) {
            ViewGroup.LayoutParams lp = mJoystickViewRight.getLayoutParams();
            lp.width = stickPx;
            lp.height = stickPx;
            mJoystickViewRight.setLayoutParams(lp);
        }

        boolean dockVisible = (mActionDock == null || mActionDock.getVisibility() == View.VISIBLE);
        int stickBottomMargin = portrait
                ? dp(dockVisible ? 64f : 18f)
                : dp(12f);
        int sideMarginBase = portrait ? dp(14f) : Math.max(dp(18f), Math.round(screenW * 0.03f));

        if (mStickWrapLeft != null && mStickWrapLeft.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
            RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) mStickWrapLeft.getLayoutParams();
            int leftM = Math.max(sideMarginBase, mSafeInsetLeftPx + dp(10f));
            lp.leftMargin = leftM;
            if (Build.VERSION.SDK_INT >= 17) lp.setMarginStart(leftM);
            lp.bottomMargin = stickBottomMargin;
            mStickWrapLeft.setLayoutParams(lp);
        }
        if (mStickWrapRight != null && mStickWrapRight.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
            RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) mStickWrapRight.getLayoutParams();
            int rightM = Math.max(sideMarginBase, mSafeInsetRightPx + dp(10f));
            lp.rightMargin = rightM;
            if (Build.VERSION.SDK_INT >= 17) lp.setMarginEnd(rightM);
            lp.bottomMargin = stickBottomMargin;
            mStickWrapRight.setLayoutParams(lp);
        }

        if (mSettingsCardScroll != null && mSettingsCardScroll.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mSettingsCardScroll.getLayoutParams();
            int maxCardW = portrait ? dp(430f) : dp(520f);
            lp.width = Math.min(maxCardW, Math.round(screenW * 0.93f));
            mSettingsCardScroll.setLayoutParams(lp);
        }

        if (mPosHoldDiagView != null) {
            mPosHoldDiagView.setMaxWidth(portrait
                    ? (screenW - dp(24f))
                    : Math.min(dp(460f), Math.round(screenW * 0.54f)));
        }

        applyStatusBannerVerticalMargin();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        mDesiredPortraitMode = (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT);
        applyResponsiveLayoutForOrientation();
        setHideyBar();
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

    private void initializeMenuButtons() {
        if (mConnectPillBtn != null) {
            mConnectPillBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    TinyDroneLog.write("CONNECT", "Connect button pressed; log=" + TinyDroneLog.getPath());
                    try {
                        if (mPresenter != null && mPresenter.getCrazyflie() != null
                                && mPresenter.getCrazyflie().isConnected()) {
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
        }

        View diagBtn = findViewById(R.id.button_flight_diagnostics);
        if (diagBtn != null) {
            diagBtn.setOnClickListener(v -> showFlightDiagnostics());
        }

        if (mSettingsCircleBtn != null) {
            mSettingsCircleBtn.setOnClickListener(v -> openInAppSettingsModal());
        }
    }

    private void showFlightDiagnostics() {
        final FlightDiagnostics recorder = flightDiagnostics;
        final File saved = new File(getFilesDir(), "TinyDrone-flight-staging.csv");
        String diagMsg = (recorder == null ? "通过 Wi-Fi 连接后可录制飞控遥测（按时间戳保存至 Download）。" : recorder.result)
                + "\n\nApp运行日志路径：\n" + TinyDroneLog.getPath();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle("飞行诊断")
                .setMessage(diagMsg)
                .setNegativeButton("关闭", null);
        if (recorder != null && recorder.isAlive()) {
            dialog.setPositiveButton("停止录制", (d, which) -> {
                recorder.recording = false;
                new Thread(() -> {
                    try {
                        recorder.join(3500L);
                    } catch (InterruptedException ignored) {
                    }
                    if (isAutoSaveLogEnabled() && saved.exists() && saved.length() > 0L) {
                        String tsName = "tiny-drone-app-diag-" + PosHoldCsvLogger.formatTimestampForFile() + ".csv";
                        String dlPath = PosHoldCsvLogger.saveFileToDownloads(MainActivity.this, saved, tsName);
                        if (dlPath != null) {
                            showToastie("诊断日志已保存至 " + dlPath);
                        }
                    } else if (!isAutoSaveLogEnabled()) {
                        showToastie("诊断已停止（自动保存日志已关闭，未写入 Download）");
                    }
                }, "flight-diag-save").start();
            });
        } else {
            dialog.setPositiveButton("开始录制", (d, which) -> {
                if (!isAutoSaveLogEnabled()) {
                    showToastie("请先在设置中开启「自动保存日志」");
                    return;
                }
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
            if (isAutoSaveLogEnabled() && saved.length() > 0) {
                dialog.setNeutralButton("保存到 Download", (d, which) -> {
                    String tsName = "tiny-drone-app-diag-" + PosHoldCsvLogger.formatTimestampForFile() + ".csv";
                    String dlPath = PosHoldCsvLogger.saveFileToDownloads(MainActivity.this, saved, tsName);
                    showToastie(dlPath != null ? ("已保存至 " + dlPath) : "保存失败");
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

    private void connectUDP() {
        TinyDroneLog.write("CONNECT", "Calling MainPresenter.connectUDP");
        mPresenter.connectUDP(mCacheDir);
    }

    private void checkLocationSettings() {
        LocationManager service = (LocationManager) getSystemService(LOCATION_SERVICE);
        boolean isEnabled = service != null && service.isProviderEnabled(LocationManager.GPS_PROVIDER);
        if (!isEnabled) {
            final AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("位置服务提示");
            builder.setMessage("Remote ID 地面站报送需要开启系统位置服务，是否前往开启？（不开启也可直接连接飞行）");
            builder.setPositiveButton("去开启", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                    startActivity(intent);
                }
            });
            builder.setNegativeButton("直接连接", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialogInterface, int i) {
                    connect();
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
        TinyDroneLog.retryFlushPending();
        if (requestCode == MY_PERMISSIONS_REQUEST_LOCATION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                checkLocationSettings();
            } else {
                // RID station sender gracefully degrades to time-only without blocking UDP flight control
                connect();
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mVideoView != null && mGlSurfacePaused) {
            mVideoView.onResume();
            mGlSurfacePaused = false;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mVideoView != null && mGlSurfacePaused) {
            mVideoView.onResume();
            mGlSurfacePaused = false;
        }
        boolean openFwRequested = mPreferences.getBoolean(
                PreferencesActivity.KEY_REQUEST_OPEN_FIRMWARE_UPDATE, false);
        if (openFwRequested) {
            mResumeUdpAfterPreferences = false;
            mPreferences.edit()
                    .putBoolean(PreferencesActivity.KEY_REQUEST_OPEN_FIRMWARE_UPDATE, false)
                    .apply();
            if (mPresenter != null) mPresenter.disconnect();
        }
        View diagBtn = findViewById(R.id.button_flight_diagnostics);
        if (diagBtn != null) {
            diagBtn.setVisibility(mPreferences.getBoolean(
                    PreferencesActivity.KEY_PREF_FLIGHT_DIAGNOSTICS, false)
                    ? View.VISIBLE : View.GONE);
        }
        PreferencesActivity.setDefaultJoystickSize(this);
        mJoystickViewLeft.setPreferences(mPreferences);
        mJoystickViewRight.setPreferences(mPreferences);
        mControls.setControlConfig();
        mGamepadController.setControlConfig();
        updateStickAxisLabels();
        mCarefreeMode = mPreferences.getBoolean(PREF_CAREFREE_MODE, false);
        boolean yawLocked = !mCarefreeMode && mPreferences.getBoolean(PREF_YAW_LOCKED, true);
        applyFlightModeState(mCarefreeMode, yawLocked);
        if (!mUdpConnected) {
            resetInputMethod();
            if (mRingEffectButton != null) mRingEffectButton.setEnabled(false);
            if (mHeadlightButton != null) mHeadlightButton.setEnabled(false);
            if (mBuzzerSoundButton != null) mBuzzerSoundButton.setEnabled(false);
        } else if (mController != null) {
            if (mController instanceof TouchController) {
                ((TouchController) mController).setAltitudeHoldControl(
                        PosHoldTelemetry.isAssistedMode(mCurrentFlightMode));
                ((TouchController) mController).setOuterRingPalmRejection(
                        mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
            }
            mController.enable();
        }
        applyScreenOrientationPolicy(false);
        applyCameraFlipState();
        applyVideoFitState();
        applyResponsiveLayoutForOrientation();
        refreshSettingsModalFromPreferences();
        setHideyBar();
        TinyDroneLog.setEnabled(this, isAutoSaveLogEnabled());
        if (!isAutoSaveLogEnabled() && mPosHoldCsvLogger.isAutoLogging()) {
            mUiHandler.removeCallbacks(mTakeoffBlockedLogRunnable);
            mPosHoldCsvLogger.cancelLogging();
        }
        updateHudModeAndHeightPill();
        syncPosHoldButtons();
        if (mDroneWebClient != null) {
            mDroneWebClient.setDesiredVideoConfig(isUdpWidescreenEnabled(), isAdaptiveQsEnabled());
            mDroneWebClient.setDesiredPdcaLearning(isPdcaLearningEnabled());
            if (!mUdpConnected && !mResumeUdpAfterPreferences) {
                mDroneWebClient.probeFeaturesAsync();
            }
        }
        if (mResumeUdpAfterPreferences) {
            mResumeUdpAfterPreferences = false;
            if (!mUdpConnected && !openFwRequested) {
                connectUDP();
            }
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
        // Translucent system overlays (e.g. Android "This Wi-Fi has no internet access" dialog)
        // invoke onPause() while MainActivity remains visible: safely center sticks WITHOUT
        // tearing down the active UDP link or freezing OpenGL video!
        if (PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            centerAssistedSticksImmediate();
        } else if (mControls != null) {
            mControls.resetAxisValues();
            updateFlightData();
        }
        if (isFinishing()) {
            if (mController != null) mController.disable();
            if (mPresenter != null) mPresenter.disconnect();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.d(LOG_TAG, "onStop()");
        if (mControls != null) {
            mControls.resetAxisValues();
        }
        if (mController != null) {
            mController.disable();
        }
        updateFlightData();
        if (mPresenter != null) {
            mPresenter.disconnect();
        }
        if (mVideoView != null && !mGlSurfacePaused) {
            mVideoView.onPause();
            mGlSurfacePaused = true;
        }
    }

    @Override
    protected void onDestroy() {
        if (flightDiagnostics != null) flightDiagnostics.recording = false;
        mVideoStatsRunning = false;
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
        WifiLinkBooster.shutdownAll(this);
        VideoBitmapPool.clear();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (mSettingsOverlay != null && mSettingsOverlay.getVisibility() == View.VISIBLE) {
            closeInAppSettingsModal();
            return;
        }
        if (mDoubleBackToExitPressedOnce) {
            super.onBackPressed();
            return;
        }
        this.mDoubleBackToExitPressedOnce = true;
        Toast.makeText(this, "再按一次返回键退出 TinyDrone", Toast.LENGTH_SHORT).show();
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
        if (hasFocus) {
            setHideyBar();
        }
    }

    @TargetApi(Build.VERSION_CODES.KITKAT)
    private void setHideyBar() {
        int newUiOptions = getWindow().getDecorView().getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 14) {
            newUiOptions |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        }
        if (Build.VERSION.SDK_INT >= 16) {
            newUiOptions |= View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        }
        if (Build.VERSION.SDK_INT >= 19) {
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
        if (!PosHoldTelemetry.isAssistedMode(mCurrentFlightMode)) {
            boolean activeNow = getCurrentStickThrust() >= 1000;
            if (activeNow != mStabilizeThrottleActive) {
                mStabilizeThrottleActive = activeNow;
                updateHudModeAndHeightPill();
                syncPosHoldButtons();
            }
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
        IController prev = mController;
        if (prev != null) {
            prev.disable();
        }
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
            mSoundPool.play(sound, 1.0f, 1.0f, 1, 0, 1.0f);
        }
    }

    public void switchLedRingEffect(View view) {
        if (mPresenter != null) mPresenter.runAltAction("ring.effect");
    }

    public void toggleHeadlight(View view) {
        if (mPresenter != null) mPresenter.runAltAction("ring.headlightEnable");
    }

    public void playBuzzerSound(View view) {
        if (mPresenter != null) mPresenter.runAltAction("sound.effect:10");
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
        mLatestRelativeHeightM = relativeHeight;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mFlightDataView != null) mFlightDataView.updateRelativeHeight(relativeHeight);
                updateHudModeAndHeightPill();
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
        List<UsbDevice> usbDeviceList = UsbLinkAndroid.findUsbDevices(
                usbManager, (short) Crazyradio.CRADIO_VID, (short) Crazyradio.CRADIO_PID);
        return !usbDeviceList.isEmpty();
    }

    public void setBatteryLevel(final float battery) {
        final boolean hasReading = battery > 0.0f && !Float.isNaN(battery) && !Float.isInfinite(battery);
        mLastKnownBatteryV = hasReading ? battery : -1.0f;
        final boolean criticalBattery = hasReading && battery < CRITICAL_BATTERY_VOLTAGE;
        final boolean amberBattery = hasReading && battery >= CRITICAL_BATTERY_VOLTAGE
                && battery < LOW_BATTERY_AMBER_VOLTAGE;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mBatteryMeter != null) {
                    mBatteryMeter.setVoltage(hasReading ? battery : -1.0f);
                }
                if (mTextView_battery == null || mBatteryPill == null) return;
                if (!hasReading) {
                    mTextView_battery.setText("-- V");
                    mTextView_battery.setTextColor(0xF2FFFFFF);
                    mBatteryPill.setBackgroundResource(R.drawable.hud_pill_bg);
                    setLowBatteryWarning(false);
                    return;
                }
                mTextView_battery.setText(String.format(Locale.US, "%.2f V", battery));
                if (criticalBattery) {
                    mTextView_battery.setTextColor(0xFFFF9B98);
                    mBatteryPill.setBackgroundResource(R.drawable.hud_pill_critical_bg);
                } else if (amberBattery) {
                    mTextView_battery.setTextColor(0xFFFFD670);
                    mBatteryPill.setBackgroundResource(R.drawable.hud_pill_amber_bg);
                } else {
                    mTextView_battery.setTextColor(0xF2FFFFFF);
                    mBatteryPill.setBackgroundResource(R.drawable.hud_pill_bg);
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
        mBatteryWarningBlinkOn = false;
        mBatteryWarningHandler.post(mBatteryWarningRunnable);
    }

    private void stopLowBatteryWarning() {
        mLowBatteryWarningActive = false;
        mBatteryWarningBlinkOn = false;
        mBatteryWarningHandler.removeCallbacks(mBatteryWarningRunnable);
        if (mBatteryPill != null) mBatteryPill.setAlpha(1.0f);
    }

    private void setYawLocked(boolean locked) {
        int mode = 2;
        try {
            if (mPreferences != null) {
                mode = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MODE, "2"));
            }
        } catch (Exception ignored) {
        }
        boolean yawOnRightStick = (mode == 3 || mode == 4);
        if (mJoystickViewLeft != null) {
            mJoystickViewLeft.setHorizontalLocked(!yawOnRightStick && locked);
        }
        if (mJoystickViewRight != null) {
            mJoystickViewRight.setHorizontalLocked(yawOnRightStick && locked);
        }
        if (mControls != null) mControls.setYawLocked(locked);
        mPreferences.edit().putBoolean(PREF_YAW_LOCKED, locked).apply();
        syncYawQuickButtonState();
    }

    private void setCarefreeMode(boolean enabled) {
        if (mCurrentFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) {
            enabled = false;
        }
        mCarefreeMode = enabled;
        mPreferences.edit().putBoolean(PREF_CAREFREE_MODE, enabled).apply();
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
                PreferencesActivity.KEY_PREF_CAMERA_FLIP_HORIZONTAL, false);
        boolean vertical = enabled && mPreferences.getBoolean(
                PreferencesActivity.KEY_PREF_CAMERA_FLIP_VERTICAL, false);
        if (mVideoView != null) {
            mVideoView.setCameraFlip(horizontal, vertical);
        }
    }

    private void applyVideoFitState() {
        if (mVideoView != null) {
            mVideoView.setVideoFitCover(isVideoCoverEnabled());
            mVideoView.setPortraitMode(isCurrentlyPortrait());
        }
    }

    public synchronized void ensureVideoReceiver() {
        if (mVideoReceiver != null && mVideoReceiver.isAlive()) return;
        mVideoReceiver = new UdpVideoReceiver(getApplicationContext(), new UdpVideoReceiver.Listener() {
            @Override
            public void onVideoFrame(final Bitmap frame) {
                postLatestVideoFrame(frame);
            }

            @Override
            public void onVideoStatus(final String status) {
                mVideoLiveUiShown.set(false);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!mUdpConnected) return;
                        if (mVideoStatusView != null) {
                            mVideoStatusView.setText(status);
                            mVideoStatusView.setVisibility(View.VISIBLE);
                        }
                        if (mLiveDotView != null) {
                            mLiveDotView.setBackgroundResource(R.drawable.hud_live_dot_idle);
                        }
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
            mVideoLiveUiShown.set(false);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    stopVideoStatsTicker();
                    if (mVideoView != null) {
                        mVideoView.clearVideoStage();
                    }
                    if (mVideoStatusView != null) {
                        mVideoStatusView.setText(R.string.video_waiting);
                        mVideoStatusView.setVisibility(View.VISIBLE);
                    }
                }
            });
        }
    }

    private void postLatestVideoFrame(Bitmap frame) {
        if (mVideoView != null) {
            mVideoView.submitFrame(frame);
        } else if (frame != null && !frame.isRecycled()) {
            VideoBitmapPool.release(frame);
            return;
        }
        mDisplayedFrameCount++;
        // Zero UI-thread Runnable churn during steady 35 FPS streaming: only notify UI
        // thread once when transitioning from waiting/stalled state to live video.
        if (mVideoLiveUiShown.compareAndSet(false, true)) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (mVideoStatusView != null && mVideoStatusView.getVisibility() != View.GONE) {
                        mVideoStatusView.setVisibility(View.GONE);
                    }
                    if (mLiveDotView != null) {
                        mLiveDotView.setBackgroundResource(R.drawable.hud_live_dot_active);
                    }
                }
            });
        }
    }

    private void startVideoStatsTicker() {
        mDisplayedFrameCount = 0;
        if (mVideoReceiver != null) {
            mVideoReceiver.getAndResetReceivedFrameCount();
        }
        mVideoFpsWindowStartMs = SystemClock.elapsedRealtime();
        mVideoStatsRunning = true;
        mUiHandler.removeCallbacks(mVideoStatsTickRunnable);
        mUiHandler.postDelayed(mVideoStatsTickRunnable, 1000L);
    }

    private void stopVideoStatsTicker() {
        mVideoStatsRunning = false;
        mUiHandler.removeCallbacks(mVideoStatsTickRunnable);
        mDisplayedFrameCount = 0;
        mVideoFpsWindowStartMs = 0L;
        if (mLiveDotView != null) {
            mLiveDotView.setBackgroundResource(R.drawable.hud_live_dot_idle);
        }
        if (mVideoStatsText != null) {
            mVideoStatsText.setText(R.string.hud_video_stats_initial);
        }
        if (mFlightDataView != null) {
            mFlightDataView.updateVideoFps(0.0f);
        }
    }

    public void setLinkQualityText(final String quality) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mTextView_linkQuality != null) {
                    mTextView_linkQuality.setText(format(R.string.linkQuality_text, quality));
                }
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
        updateConnectPillState(true);
    }

    public void setConnectionButtonConnectedBle() {
        updateConnectPillState(true);
    }

    public void setConnectionButtonDisconnected() {
        updateConnectPillState(false);
    }

    public void setConnectionButtonBackground(final int drawable) {
        // Legacy hook retained for source compatibility
    }

    private void updateConnectPillState(final boolean connected) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mConnectPillBtn != null) {
                    mConnectPillBtn.setBackgroundResource(connected
                            ? R.drawable.hud_pill_connected_bg
                            : R.drawable.hud_pill_bg);
                }
                if (mConnectLabel != null) {
                    mConnectLabel.setText(connected
                            ? R.string.hud_connect_connected
                            : R.string.hud_connect_disconnected);
                }
                if (mConnectLinkIcon != null) {
                    mConnectLinkIcon.setIconColor(connected ? 0xFF5EE6B5 : 0xD1FFFFFF);
                }
            }
        });
    }

    public void setBuzzerSoundButtonEnablement(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mBuzzerSoundButton != null) mBuzzerSoundButton.setEnabled(enabled);
            }
        });
    }

    public void setRingEffectButtonEnablement(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mRingEffectButton != null) mRingEffectButton.setEnabled(enabled);
            }
        });
    }

    public void setHeadlightButtonEnablement(final boolean enabled) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mHeadlightButton != null) mHeadlightButton.setEnabled(enabled);
            }
        });
    }

    public void toggleHeadlightButtonColor(final boolean toggle) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (mHeadlightButton != null) {
                    mHeadlightButton.setColorFilter(toggle ? Color.parseColor("#00FF00") : Color.BLACK);
                }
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
