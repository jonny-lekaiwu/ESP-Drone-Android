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

package se.bitcraze.crazyfliecontrol.prefs;

import java.io.IOException;

import se.bitcraze.crazyflie.lib.crazyradio.ConnectionData;
import se.bitcraze.crazyflie.lib.crazyradio.Crazyradio;
import se.bitcraze.crazyfliecontrol.prefs.SelectConnectionDialogFragment.SelectCrazyflieDialogListener;
import se.bitcraze.crazyfliecontrol2.DroneWebClient;
import se.bitcraze.crazyfliecontrol2.MainActivity;
import se.bitcraze.crazyfliecontrol2.PosHoldTelemetry;
import se.bitcraze.crazyfliecontrol2.TinyDroneLog;
import se.bitcraze.crazyfliecontrol2.UsbLinkAndroid;
import android.annotation.TargetApi;
import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.content.pm.ActivityInfo;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceClickListener;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;

import androidx.core.app.NavUtils;

import android.preference.PreferenceScreen;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.MenuItem;
import android.widget.Toast;

import com.tinydrone.android.R;
import com.tinydrone.android.BuildConfig;

public class PreferencesActivity extends PreferenceActivity {

    private static final String LOG_TAG = "PreferencesActivity";

    public static final String KEY_PREF_RADIO_CHANNEL = "pref_radiochannel";
    public static final String KEY_PREF_RADIO_DATARATE = "pref_radiodatarate";
    public static final String KEY_PREF_RADIO_SCAN = "pref_radio_scan";
    public static final String KEY_PREF_RADIO_STATS = "pref_radio_stats";
    public static final String KEY_PREF_BLATENCY_BOOL = "pref_blatency_bool";

    public static final String KEY_PREF_MODE = "pref_mode";
    public static final String KEY_PREF_DEADZONE = "pref_deadzone";
    public static final String KEY_PREF_ROLLTRIM = "pref_rolltrim";
    public static final String KEY_PREF_PITCHTRIM = "pref_pitchtrim";
    public static final String KEY_PREF_AFC_BOOL = "pref_afc_bool";
    public static final String KEY_PREF_AFC_SCREEN = "pref_afc_screen";
    public static final String KEY_PREF_MAX_ROLLPITCH_ANGLE = "pref_maxrollpitchangle";
    public static final String KEY_PREF_MAX_YAW_ANGLE = "pref_maxyawangle";
    public static final String KEY_PREF_MAX_THRUST = "pref_maxthrust";
    public static final String KEY_PREF_MIN_THRUST = "pref_minthrust";
    public static final String KEY_PREF_XMODE = "pref_xmode";
    public static final String KEY_PREF_RESET_AFC = "pref_reset_afc";

    public static final String KEY_PREF_CONTROLLER = "pref_controller";
    public static final String KEY_PREF_USE_GYRO_BOOL = "pref_use_gyro_bool";
    public static final String KEY_PREF_GYRO_AMP = "pref_gyro_amp";
    public static final String KEY_PREF_BTN_SCREEN = "pref_btn_screen";
    public static final String KEY_PREF_TOUCH_THRUST_FULL_TRAVEL = "pref_touch_thrust_full_travel";
    public static final String KEY_RUNTIME_ALTITUDE_HOLD_ACTIVE = "runtime_altitude_hold_active";
    public static final String KEY_RUNTIME_FLIGHT_MODE = "runtime_flight_mode";
    public static final String KEY_RUNTIME_FIRMWARE_VERSION = "runtime_firmware_version";
    public static final String KEY_PREF_RIGHT_ANALOG_X_AXIS = "pref_right_analog_x_axis";
    public static final String KEY_PREF_RIGHT_ANALOG_Y_AXIS = "pref_right_analog_y_axis";
    public static final String KEY_PREF_LEFT_ANALOG_X_AXIS = "pref_left_analog_x_axis";
    public static final String KEY_PREF_LEFT_ANALOG_Y_AXIS = "pref_left_analog_y_axis";
    public static final String KEY_PREF_SPLITAXIS_YAW_BOOL = "pref_splitaxis_yaw_bool";
    public static final String KEY_PREF_SPLITAXIS_YAW_LEFT_AXIS = "pref_splitaxis_yaw_left_axis";
    public static final String KEY_PREF_SPLITAXIS_YAW_RIGHT_AXIS = "pref_splitaxis_yaw_right_axis";
    public static final String KEY_PREF_EMERGENCY_BTN = "pref_emergency_btn";
    public static final String KEY_PREF_ROLLTRIM_PLUS_BTN = "pref_rolltrim_plus_btn";
    public static final String KEY_PREF_ROLLTRIM_MINUS_BTN = "pref_rolltrim_minus_btn";
    public static final String KEY_PREF_PITCHTRIM_PLUS_BTN = "pref_pitchtrim_plus_btn";
    public static final String KEY_PREF_PITCHTRIM_MINUS_BTN = "pref_pitchtrim_minus_btn";
    public static final String KEY_PREF_RESET_BTN = "pref_reset_btn";
    public static final String KEY_PREF_ALT1_BTN = "pref_alt1_btn";
    public static final String KEY_PREF_ALT1_ACTION = "pref_alt1_action";
    public static final String KEY_PREF_ALT2_BTN = "pref_alt2_btn";
    public static final String KEY_PREF_ALT2_ACTION = "pref_alt2_action";
    public static final String KEY_PREF_HOVER_BTN = "pref_hover_btn";

    public static final String KEY_PREF_JOYSTICK_SIZE = "pref_touch_slider_size";

    public static final String KEY_PREF_SCREEN_ROTATION_LOCK_BOOL = "pref_screen_rotation_lock_bool";
    public static final String KEY_PREF_IMMERSIVE_MODE_BOOL = "pref_immersive_mode_bool";
    public static final String KEY_PREF_SHOW_CONSOLE_BOOL = "pref_show_console_bool";
    public static final String KEY_PREF_FLIGHT_DIAGNOSTICS = "pref_flight_diagnostics";
    public static final String KEY_PREF_CAMERA_FLIP_ENABLED = "pref_camera_flip_enabled";
    public static final String KEY_PREF_CAMERA_FLIP_HORIZONTAL = "pref_camera_flip_horizontal";
    public static final String KEY_PREF_CAMERA_FLIP_VERTICAL = "pref_camera_flip_vertical";
    public static final String KEY_PREF_CAMERA_FLIP_INITIALIZED = "pref_camera_flip_initialized_v1";

    public static void setCameraFlipEnabledWithPersistedLogic(SharedPreferences prefs, boolean enable) {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean(KEY_PREF_CAMERA_FLIP_ENABLED, enable);
        if (enable && !prefs.getBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, false)) {
            ed.putBoolean(KEY_PREF_CAMERA_FLIP_HORIZONTAL, true);
            ed.putBoolean(KEY_PREF_CAMERA_FLIP_VERTICAL, true);
            ed.putBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, true);
        }
        ed.apply();
    }

    // Web-UI Synchronized Preferences
    public static final String KEY_PREF_UDP_WIDESCREEN = "pref_udp_widescreen";
    public static final String KEY_PREF_ADAPTIVE_QS = "pref_adaptive_qs";
    public static final String KEY_PREF_VIDEO_COVER = "pref_video_cover";
    public static final String KEY_PREF_AUTO_SAVE_LOG = "pref_auto_save_log";
    public static final String KEY_PREF_SHOW_DETAIL_DIAG = "pref_show_detail_diag";
    public static final String KEY_PREF_PDCA_LEARNING = "pref_pdca_learning";
    public static final String KEY_PREF_FIRMWARE_VERSION = "pref_firmware_version";
    public static final String KEY_PREF_FIRMWARE_UPDATE = "pref_firmware_update";
    public static final String KEY_PREF_EXPORT_APP_LOG = "pref_export_app_log";
    public static final String KEY_PREF_RESET_WEB_SETTINGS = "pref_reset_web_settings";
    public static final String KEY_REQUEST_OPEN_FIRMWARE_UPDATE = "request_open_firmware_update";

    private static final int RADIOCHANNEL_UPPER_LIMIT = 125;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Display the fragment as the main content.
        getFragmentManager().beginTransaction().replace(android.R.id.content, new PreferencesFragment()).commit();

        this.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

        setupActionBar();
    }

    public static class PreferencesFragment extends PreferenceFragment implements OnSharedPreferenceChangeListener {
        private SharedPreferences mSharedPreferences;

        private String mRadioChannelDefaultValue;
        private String mDeadzoneDefaultValue;
        private String mMaxRollPitchAngleDefaultValue;
        private String mMaxYawAngleDefaultValue;
        private String mMaxThrustDefaultValue;
        private String mMinThrustDefaultValue;

        private String mGyroAmpDefaultValue;

        private String mJoystickSizeDefaultValue;

        private String mRightAnalogXAxisDefaultValue;
        private String mRightAnalogYAxisDefaultValue;
        private String mLeftAnalogXAxisDefaultValue;
        private String mLeftAnalogYAxisDefaultValue;
        private String mSplitAxisLeftAxisDefaultValue;
        private String mSplitAxisRightAxisDefaultValue;
        private String mEmergencyBtnDefaultValue;
        private String mRollTrimPlusBtnDefaultValue;
        private String mRollTrimMinusBtnDefaultValue;
        private String mPitchTrimPlusBtnDefaultValue;
        private String mPitchTrimMinusBtnDefaultValue;
        private String mAlt1BtnDefaultValue;
        private String mAlt2BtnDefaultValue;
        private String mHoverBtnDefaultValue;

        private String[] mDatarateStrings;

        private boolean mNoGyroSensor = false;
        private PreferenceScreen mAppPreferenceScreen;
        private PreferenceCategory mCameraFlipOptions;
        private boolean mCameraFlipOptionsAttached;
        private PreferenceCategory mWebSyncCategory;
        private CheckBoxPreference mPdcaLearningPref;
        private boolean mPdcaLearningAttached;
        private Preference mFirmwareVersionPref;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            // Load the preferences from an XML resource
            addPreferencesFromResource(R.xml.preferences);

            Preference versionPreference = findPreference("pref_app_version");
            if (versionPreference != null) {
                versionPreference.setSummary("v" + BuildConfig.VERSION_NAME);
            }

            mSharedPreferences = PreferenceManager.getDefaultSharedPreferences(getActivity());
            setInitialSummaries();

            mDatarateStrings = getResources().getStringArray(R.array.radioDatarateEntries);

            Preference connectionSettings = findPreference("pref_radio_screen");
            if (connectionSettings != null) {
                getPreferenceScreen().removePreference(connectionSettings);
            }
            Preference bootloader = findPreference("pref_bootload");
            if (bootloader != null) {
                getPreferenceScreen().removePreference(bootloader);
            }

            mAppPreferenceScreen = (PreferenceScreen) findPreference("pref_app_screen");
            mCameraFlipOptions = (PreferenceCategory) findPreference("pref_camera_flip_options");
            mCameraFlipOptionsAttached = mCameraFlipOptions != null;
            setCameraFlipOptionsVisible(mSharedPreferences.getBoolean(KEY_PREF_CAMERA_FLIP_ENABLED, false));

            mWebSyncCategory = (PreferenceCategory) findPreference("pref_web_sync_category");
            mPdcaLearningPref = (CheckBoxPreference) findPreference(KEY_PREF_PDCA_LEARNING);
            mPdcaLearningAttached = mPdcaLearningPref != null;
            mFirmwareVersionPref = findPreference(KEY_PREF_FIRMWARE_VERSION);

            // Hidden by default; displayed ONLY in POSHOLD_MODE (0x02), synchronized with Web UI!
            int knownFlightMode = mSharedPreferences.getInt(
                    KEY_RUNTIME_FLIGHT_MODE, PosHoldTelemetry.FLIGHT_MODE_STABILIZE);
            setPdcaLearningVisible(knownFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);

            String cachedFwVer = mSharedPreferences.getString(KEY_RUNTIME_FIRMWARE_VERSION, "");
            if (mFirmwareVersionPref != null && cachedFwVer != null && !cachedFwVer.isEmpty()) {
                mFirmwareVersionPref.setSummary(cachedFwVer);
            }
            probeDroneFeaturesForSettings();
        }

        private void setCameraFlipOptionsVisible(boolean visible) {
            if (mAppPreferenceScreen == null || mCameraFlipOptions == null) return;
            if (visible && !mCameraFlipOptionsAttached) {
                mAppPreferenceScreen.addPreference(mCameraFlipOptions);
                mCameraFlipOptionsAttached = true;
            } else if (!visible && mCameraFlipOptionsAttached) {
                mAppPreferenceScreen.removePreference(mCameraFlipOptions);
                mCameraFlipOptionsAttached = false;
            }
        }

        private void setPdcaLearningVisible(boolean enabledInPosHold) {
            if (mPdcaLearningPref == null) return;
            mPdcaLearningPref.setEnabled(enabledInPosHold);
        }

        private void probeDroneFeaturesForSettings() {
            Thread t = new Thread(() -> {
                final Activity act = getActivity();
                if (act == null) return;
                final PosHoldTelemetry.FeaturesInfo info =
                        DroneWebClient.fetchDefaultFeaturesBlocking(act, 750);
                if (info == null) return;
                mSharedPreferences.edit()
                        .putInt(KEY_RUNTIME_FLIGHT_MODE, info.flightMode)
                        .putString(KEY_RUNTIME_FIRMWARE_VERSION,
                                info.version != null ? info.version : "")
                        .apply();
                final Activity uiAct = getActivity();
                if (uiAct == null) return;
                uiAct.runOnUiThread(() -> {
                    if (!isAdded()) return;
                    if (mFirmwareVersionPref != null && info.version != null && !info.version.isEmpty()) {
                        mFirmwareVersionPref.setSummary(info.version);
                    }
                    setPdcaLearningVisible(info.flightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
                });
            }, "TinyDrone-prefs-features");
            t.setDaemon(true);
            t.start();
        }

        private void syncPdcaLearningToDroneAsync(final boolean enabled) {
            final Activity act = getActivity();
            if (act == null) return;
            Thread t = new Thread(() -> {
                int mode = mSharedPreferences.getInt(
                        KEY_RUNTIME_FLIGHT_MODE, PosHoldTelemetry.FLIGHT_MODE_STABILIZE);
                if (mode != PosHoldTelemetry.FLIGHT_MODE_POSHOLD) return;
                int cmd = enabled ? PosHoldTelemetry.CMD_PDCA_LEARN_ON
                                  : PosHoldTelemetry.CMD_PDCA_LEARN_OFF;
                DroneWebClient.sendDefaultCommandBlocking(act, cmd);
            }, "TinyDrone-prefs-pdca");
            t.setDaemon(true);
            t.start();
        }

        private void syncVideoConfigToDroneAsync(final boolean widescreen, final boolean adaptiveQs) {
            final Activity act = getActivity();
            if (act == null) return;
            Thread t = new Thread(() -> DroneWebClient.sendDefaultVideoConfigBlocking(act, widescreen, adaptiveQs),
                    "TinyDrone-prefs-vq");
            t.setDaemon(true);
            t.start();
        }

        private void resetWebSyncedSettings() {
            mSharedPreferences.edit()
                    .putString(KEY_PREF_ROLLTRIM, "0.0")
                    .putString(KEY_PREF_PITCHTRIM, "0.0")
                    .putBoolean(MainActivity.PREF_CAREFREE_MODE, false)
                    .putBoolean(MainActivity.PREF_YAW_LOCKED, true)
                    .putBoolean(KEY_PREF_UDP_WIDESCREEN, true)
                    .putBoolean(KEY_PREF_ADAPTIVE_QS, true)
                    .putBoolean(KEY_PREF_VIDEO_COVER, true)
                    .putBoolean(KEY_PREF_CAMERA_FLIP_ENABLED, false)
                    .putBoolean(KEY_PREF_CAMERA_FLIP_HORIZONTAL, false)
                    .putBoolean(KEY_PREF_CAMERA_FLIP_VERTICAL, false)
                    .putBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, false)
                    .putBoolean(KEY_PREF_SCREEN_ROTATION_LOCK_BOOL, true)
                    .putBoolean(KEY_PREF_AUTO_SAVE_LOG, true)
                    .putBoolean(KEY_PREF_SHOW_DETAIL_DIAG, true)
                    .putBoolean(KEY_PREF_PDCA_LEARNING, false)
                    .apply();

            Preference rollPref = findPreference(KEY_PREF_ROLLTRIM);
            if (rollPref != null) rollPref.setSummary("0.0");
            Preference pitchPref = findPreference(KEY_PREF_PITCHTRIM);
            if (pitchPref != null) pitchPref.setSummary("0.0");
            CheckBoxPreference flipPref = (CheckBoxPreference) findPreference(KEY_PREF_CAMERA_FLIP_ENABLED);
            if (flipPref != null) flipPref.setChecked(false);
            CheckBoxPreference flipH = (CheckBoxPreference) findPreference(KEY_PREF_CAMERA_FLIP_HORIZONTAL);
            if (flipH != null) flipH.setChecked(false);
            CheckBoxPreference flipV = (CheckBoxPreference) findPreference(KEY_PREF_CAMERA_FLIP_VERTICAL);
            if (flipV != null) flipV.setChecked(false);
            setCameraFlipOptionsVisible(false);
            CheckBoxPreference rotLock = (CheckBoxPreference) findPreference(KEY_PREF_SCREEN_ROTATION_LOCK_BOOL);
            if (rotLock != null) rotLock.setChecked(true);
            CheckBoxPreference autoLog = (CheckBoxPreference) findPreference(KEY_PREF_AUTO_SAVE_LOG);
            if (autoLog != null) autoLog.setChecked(true);
            CheckBoxPreference showDiag = (CheckBoxPreference) findPreference(KEY_PREF_SHOW_DETAIL_DIAG);
            if (showDiag != null) showDiag.setChecked(true);
            CheckBoxPreference widePref = (CheckBoxPreference) findPreference(KEY_PREF_UDP_WIDESCREEN);
            if (widePref != null) widePref.setChecked(true);
            CheckBoxPreference aqsPref = (CheckBoxPreference) findPreference(KEY_PREF_ADAPTIVE_QS);
            if (aqsPref != null) aqsPref.setChecked(true);
            CheckBoxPreference covPref = (CheckBoxPreference) findPreference(KEY_PREF_VIDEO_COVER);
            if (covPref != null) covPref.setChecked(true);
            if (mPdcaLearningPref != null) mPdcaLearningPref.setChecked(false);

            TinyDroneLog.setEnabled(getActivity(), true);
            syncVideoConfigToDroneAsync(true, true);
            syncPdcaLearningToDroneAsync(false);
            Toast.makeText(getActivity(), "设置已恢复默认值", Toast.LENGTH_SHORT).show();
        }

        private void requestFirmwareUpdatePage() {
            Activity act = getActivity();
            if (act == null) return;
            mSharedPreferences.edit()
                    .putBoolean(KEY_REQUEST_OPEN_FIRMWARE_UPDATE, true)
                    .apply();
            try {
                Intent browserIntent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("http://" + DroneWebClient.DEFAULT_HOST + "/update"));
                startActivity(browserIntent);
            } catch (Exception e) {
                Toast.makeText(act, "请在浏览器访问 http://192.168.26.28/update", Toast.LENGTH_LONG).show();
            }
            act.finish();
        }

        @Override
        public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference) {
            if ("pref_origin_project".equals(preference.getKey())) {
                new AlertDialog.Builder(getActivity())
                        .setTitle(R.string.preferences_origin_project)
                        .setMessage(R.string.origin_project_content)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                return true;
            }
            if (KEY_PREF_EXPORT_APP_LOG.equals(preference.getKey())) {
                if (!mSharedPreferences.getBoolean(KEY_PREF_AUTO_SAVE_LOG, true)) {
                    Toast.makeText(getActivity(),
                            "自动保存日志已关闭，开启后将自动按时间戳保存至 Download 目录",
                            Toast.LENGTH_LONG).show();
                    return true;
                }
                String exported = TinyDroneLog.exportToDownloads(getActivity());
                if (exported != null) {
                    Toast.makeText(getActivity(),
                            "App运行日志已实时保存至 " + exported, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(getActivity(),
                            "暂无可导出的运行日志", Toast.LENGTH_SHORT).show();
                }
                return true;
            }
            if (KEY_PREF_RESET_WEB_SETTINGS.equals(preference.getKey())) {
                new AlertDialog.Builder(getActivity())
                        .setTitle(R.string.preferences_reset_web_settings_title)
                        .setMessage(R.string.preferences_reset_web_settings_summary)
                        .setPositiveButton(android.R.string.ok, (d, w) -> resetWebSyncedSettings())
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return true;
            }
            if (KEY_PREF_FIRMWARE_UPDATE.equals(preference.getKey())) {
                requestFirmwareUpdatePage();
                return true;
            }
            return super.onPreferenceTreeClick(preferenceScreen, preference);
        }

        /**
         * Set initial summaries and get default values
         */
        private void setInitialSummaries() {
            // Connection settings
            mRadioChannelDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_RADIO_CHANNEL, R.string.preferences_radio_channel_defaultValue);
            setSummaryArray(KEY_PREF_RADIO_DATARATE, R.string.preferences_radio_datarate_defaultValue, R.array.radioDatarateEntries, 0);
            findPreference(KEY_PREF_RADIO_SCAN).setOnPreferenceClickListener(new OnPreferenceClickListener() {

                @Override
                public boolean onPreferenceClick(Preference preference) {
                    radioScan();
                    return true;
                }
            });

            //Radio stats
            setRadioStats();
            findPreference(KEY_PREF_RADIO_STATS).setOnPreferenceClickListener(new OnPreferenceClickListener() {

                @Override
                public boolean onPreferenceClick(Preference preference) {
                    setRadioStats();
                    return true;
                }
            });

            // Flight control settings
            setSummaryArray(KEY_PREF_MODE, R.string.preferences_mode_defaultValue, R.array.modeEntries, -1);

            mDeadzoneDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_DEADZONE, R.string.preferences_deadzone_defaultValue);
            setInitialSummaryAndReturnDefaultValue(KEY_PREF_ROLLTRIM, R.string.preferences_trim_defaultValue);
            setInitialSummaryAndReturnDefaultValue(KEY_PREF_PITCHTRIM, R.string.preferences_trim_defaultValue);

            // Controller settings
            setSummaryArray(KEY_PREF_CONTROLLER, R.string.preferences_controller_defaultValue, R.array.controllerEntries, 0);
            setControllerSpecificPreferences();
            mGyroAmpDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_GYRO_AMP, R.string.preferences_gyro_amp_defaultValue);
            mJoystickSizeDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_JOYSTICK_SIZE, R.string.preferences_joystick_size_defaultValue);

            // Gamepad and button mapping
            mRightAnalogXAxisDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_RIGHT_ANALOG_X_AXIS, R.string.preferences_right_analog_x_axis_defaultValue);
            mRightAnalogYAxisDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_RIGHT_ANALOG_Y_AXIS, R.string.preferences_right_analog_y_axis_defaultValue);
            mLeftAnalogXAxisDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_LEFT_ANALOG_X_AXIS, R.string.preferences_left_analog_x_axis_defaultValue);
            mLeftAnalogYAxisDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_LEFT_ANALOG_Y_AXIS, R.string.preferences_left_analog_y_axis_defaultValue);

            findPreference(KEY_PREF_SPLITAXIS_YAW_LEFT_AXIS).setEnabled(mSharedPreferences.getBoolean(KEY_PREF_SPLITAXIS_YAW_BOOL, false));
            findPreference(KEY_PREF_SPLITAXIS_YAW_RIGHT_AXIS).setEnabled(mSharedPreferences.getBoolean(KEY_PREF_SPLITAXIS_YAW_BOOL, false));
            mSplitAxisLeftAxisDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_SPLITAXIS_YAW_LEFT_AXIS, R.string.preferences_splitaxis_yaw_left_axis_defaultValue);
            mSplitAxisRightAxisDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_SPLITAXIS_YAW_RIGHT_AXIS, R.string.preferences_splitaxis_yaw_right_axis_defaultValue);

            mEmergencyBtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_EMERGENCY_BTN, R.string.preferences_emergency_btn_defaultValue);
            mRollTrimPlusBtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_ROLLTRIM_PLUS_BTN , R.string.preferences_rolltrim_plus_btn_defaultValue);
            mRollTrimMinusBtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_ROLLTRIM_MINUS_BTN, R.string.preferences_rolltrim_minus_btn_defaultValue);
            mPitchTrimPlusBtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_PITCHTRIM_PLUS_BTN, R.string.preferences_pitchtrim_plus_btn_defaultValue);
            mPitchTrimMinusBtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_PITCHTRIM_MINUS_BTN, R.string.preferences_pitchtrim_minus_btn_defaultValue);
            mAlt1BtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_ALT1_BTN, R.string.preferences_alt1_btn_defaultValue);
            setSummaryArrayString(KEY_PREF_ALT1_ACTION, R.string.preferences_alt1_action_defaultValue, R.array.actionEntries, R.array.actionValues);
            mAlt2BtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_ALT2_BTN, R.string.preferences_alt2_btn_defaultValue);
            setSummaryArrayString(KEY_PREF_ALT2_ACTION, R.string.preferences_alt2_action_defaultValue, R.array.actionEntries, R.array.actionValues);
            mHoverBtnDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_HOVER_BTN, R.string.preferences_hover_btn_defaultValue);

            findPreference(KEY_PREF_RESET_BTN).setOnPreferenceClickListener(new OnPreferenceClickListener() {

                @Override
                public boolean onPreferenceClick(Preference preference) {
                    resetPreference(KEY_PREF_RIGHT_ANALOG_X_AXIS, mRightAnalogXAxisDefaultValue, null);
                    resetPreference(KEY_PREF_RIGHT_ANALOG_Y_AXIS, mRightAnalogYAxisDefaultValue, null);
                    resetPreference(KEY_PREF_LEFT_ANALOG_X_AXIS, mLeftAnalogXAxisDefaultValue, null);
                    resetPreference(KEY_PREF_LEFT_ANALOG_Y_AXIS, mLeftAnalogYAxisDefaultValue, null);
                    resetPreference(KEY_PREF_SPLITAXIS_YAW_BOOL, false);
                    resetPreference(KEY_PREF_SPLITAXIS_YAW_LEFT_AXIS, mSplitAxisLeftAxisDefaultValue, null);
                    resetPreference(KEY_PREF_SPLITAXIS_YAW_RIGHT_AXIS, mSplitAxisRightAxisDefaultValue, null);

                    resetPreference(KEY_PREF_EMERGENCY_BTN, mEmergencyBtnDefaultValue, null);
                    resetPreference(KEY_PREF_ROLLTRIM_PLUS_BTN, mRollTrimPlusBtnDefaultValue, null);
                    resetPreference(KEY_PREF_ROLLTRIM_MINUS_BTN, mRollTrimMinusBtnDefaultValue, null);
                    resetPreference(KEY_PREF_PITCHTRIM_PLUS_BTN, mPitchTrimPlusBtnDefaultValue, null);
                    resetPreference(KEY_PREF_PITCHTRIM_MINUS_BTN, mPitchTrimMinusBtnDefaultValue, null);
                    resetPreference(KEY_PREF_ALT1_BTN, mAlt1BtnDefaultValue, null);
                    resetPreference(KEY_PREF_ALT2_BTN, mAlt2BtnDefaultValue, null);
                    resetPreference(KEY_PREF_HOVER_BTN, mHoverBtnDefaultValue, null);
                    Toast.makeText(getActivity(), "Resetting to default values...", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });

            // Advanced flight control settings
            findPreference(KEY_PREF_AFC_SCREEN).setEnabled(mSharedPreferences.getBoolean(KEY_PREF_AFC_BOOL, false));

            mMaxRollPitchAngleDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_MAX_ROLLPITCH_ANGLE, R.string.preferences_maxRollPitchAngle_defaultValue);
            mMaxYawAngleDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_MAX_YAW_ANGLE, R.string.preferences_maxYawAngle_defaultValue);
            mMaxThrustDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_MAX_THRUST, R.string.preferences_maxThrust_defaultValue);
            mMinThrustDefaultValue = setInitialSummaryAndReturnDefaultValue(KEY_PREF_MIN_THRUST, R.string.preferences_minThrust_defaultValue);

            findPreference(KEY_PREF_RESET_AFC).setOnPreferenceClickListener(new OnPreferenceClickListener() {

                @Override
                public boolean onPreferenceClick(Preference preference) {
                    resetPreference(KEY_PREF_MAX_ROLLPITCH_ANGLE, mMaxRollPitchAngleDefaultValue, null);
                    resetPreference(KEY_PREF_MAX_YAW_ANGLE, mMaxYawAngleDefaultValue, null);
                    resetPreference(KEY_PREF_MAX_THRUST, mMaxThrustDefaultValue, null);
                    resetPreference(KEY_PREF_MIN_THRUST, mMinThrustDefaultValue, null);
                    resetPreference(KEY_PREF_XMODE, false);
                    return true;
                }
            });
        }

        private void checkGyroSensors() {
            SensorManager sensorManager = (SensorManager) getActivity().getSystemService(Context.SENSOR_SERVICE);
            CheckBoxPreference pref = (CheckBoxPreference) findPreference(KEY_PREF_USE_GYRO_BOOL);

            if (sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) == null && sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) == null) {
                pref.setEnabled(false);
                pref.setChecked(false);
                resetPreference(KEY_PREF_USE_GYRO_BOOL, false);
                mNoGyroSensor  = true;
                pref.setSummaryOff("No gyro or accelerometer sensors found");
                Log.i(LOG_TAG, "No gyro or accelerometer sensors found");
            } else {
                pref.setEnabled(true);
                mNoGyroSensor = false;
            }
        }

        private void setRadioStats() {
            Preference prefRadioStats = findPreference(KEY_PREF_RADIO_STATS);
            String defaultValue = getResources().getString(R.string.preferences_radio_stats_summary);

            UsbLinkAndroid usbLinkAndroid = null;

            try {
                usbLinkAndroid = new UsbLinkAndroid(getActivity());
                if (usbLinkAndroid != null) {
                    usbLinkAndroid.initDevice(Crazyradio.CRADIO_VID, Crazyradio.CRADIO_PID);
                    if(usbLinkAndroid.isUsbConnected()) {
                        prefRadioStats.setSummary("Firmware version: " + usbLinkAndroid.getFirmwareVersion() + "\n" +
                                				  "Serial number: " + usbLinkAndroid.getSerialNumber());
                        enableDisableRadioSettings(true);
                    } else{
                        prefRadioStats.setSummary(defaultValue);
                        enableDisableRadioSettings(false);
                    }
                } else {
                    prefRadioStats.setSummary(defaultValue);
                    enableDisableRadioSettings(false);
                }
            } catch (IllegalArgumentException e) {
                Log.d(LOG_TAG, e.getMessage());
                prefRadioStats.setSummary(defaultValue);
                enableDisableRadioSettings(false);
            } catch (IOException iae) {
                Log.e(LOG_TAG, iae.getMessage());
                prefRadioStats.setSummary(defaultValue);
                enableDisableRadioSettings(false);
            } finally {
                if (usbLinkAndroid != null) {
                    usbLinkAndroid.releaseInterface();
                }
            }
        }

        private void enableDisableRadioSettings(boolean enable) {
            findPreference(KEY_PREF_RADIO_CHANNEL).setEnabled(enable);
            findPreference(KEY_PREF_RADIO_DATARATE).setEnabled(enable);
            findPreference(KEY_PREF_RADIO_SCAN).setEnabled(enable);
            findPreference(KEY_PREF_RADIO_STATS).setEnabled(enable);
        }

        // Set summary to be the user-description for the selected value
        public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
            if (key.equals(KEY_PREF_CAMERA_FLIP_ENABLED)) {
                boolean enabled = sharedPreferences.getBoolean(key, false);
                if (enabled && !sharedPreferences.getBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, false)) {
                    sharedPreferences.edit()
                            .putBoolean(KEY_PREF_CAMERA_FLIP_HORIZONTAL, true)
                            .putBoolean(KEY_PREF_CAMERA_FLIP_VERTICAL, true)
                            .putBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, true)
                            .apply();
                    CheckBoxPreference flipH = (CheckBoxPreference) findPreference(KEY_PREF_CAMERA_FLIP_HORIZONTAL);
                    if (flipH != null) flipH.setChecked(true);
                    CheckBoxPreference flipV = (CheckBoxPreference) findPreference(KEY_PREF_CAMERA_FLIP_VERTICAL);
                    if (flipV != null) flipV.setChecked(true);
                }
                setCameraFlipOptionsVisible(enabled);
            }
            if (key.equals(KEY_PREF_CAMERA_FLIP_HORIZONTAL) || key.equals(KEY_PREF_CAMERA_FLIP_VERTICAL)) {
                if (!sharedPreferences.getBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, false)) {
                    sharedPreferences.edit().putBoolean(KEY_PREF_CAMERA_FLIP_INITIALIZED, true).apply();
                }
            }
            if (key.equals(KEY_RUNTIME_FLIGHT_MODE)) {
                int mode = sharedPreferences.getInt(KEY_RUNTIME_FLIGHT_MODE,
                        PosHoldTelemetry.FLIGHT_MODE_STABILIZE);
                setPdcaLearningVisible(mode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
            }
            if (key.equals(KEY_PREF_UDP_WIDESCREEN) || key.equals(KEY_PREF_ADAPTIVE_QS)) {
                boolean wide = sharedPreferences.getBoolean(KEY_PREF_UDP_WIDESCREEN, true);
                boolean adaptive = sharedPreferences.getBoolean(KEY_PREF_ADAPTIVE_QS, true);
                syncVideoConfigToDroneAsync(wide, adaptive);
            }
            if (key.equals(KEY_PREF_AUTO_SAVE_LOG)) {
                boolean enabled = sharedPreferences.getBoolean(KEY_PREF_AUTO_SAVE_LOG, true);
                TinyDroneLog.setEnabled(getActivity(), enabled);
            }
            if (key.equals(KEY_PREF_PDCA_LEARNING)) {
                boolean enabled = sharedPreferences.getBoolean(KEY_PREF_PDCA_LEARNING, false);
                syncPdcaLearningToDroneAsync(enabled);
                Toast.makeText(getActivity(),
                        enabled ? R.string.preferences_pdca_learning_summary_on
                                : R.string.preferences_pdca_learning_summary_off,
                        Toast.LENGTH_SHORT).show();
            }
            // Connection settings
            if (key.equals(KEY_PREF_RADIO_CHANNEL)) {
                setSummaryInt(key, mRadioChannelDefaultValue, RADIOCHANNEL_UPPER_LIMIT, "Radio channel");
            }
            if (key.equals(KEY_PREF_RADIO_DATARATE)) {
                setSummaryArray(key, R.string.preferences_radio_datarate_defaultValue, R.array.radioDatarateEntries, 0);
            }

            // Flight control settings
            if (key.equals(KEY_PREF_MODE)) {
                setSummaryArray(key, R.string.preferences_mode_defaultValue, R.array.modeEntries, -1);
            }
            if (key.equals(KEY_PREF_DEADZONE)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mDeadzoneDefaultValue));
            }
            if (key.equals(KEY_PREF_ROLLTRIM) || key.equals(KEY_PREF_PITCHTRIM)) {
                Preference p = findPreference(key);
                if (p != null) {
                    p.setSummary(sharedPreferences.getString(key, "0.0"));
                }
            }

            // Controller settings
            if (key.equals(KEY_PREF_CONTROLLER)) {
                setSummaryArray(key, R.string.preferences_controller_defaultValue, R.array.controllerEntries, 0);
                setControllerSpecificPreferences();
            }
            if (key.equals(KEY_RUNTIME_ALTITUDE_HOLD_ACTIVE)) {
                setControllerSpecificPreferences();
            }

            if (key.equals(KEY_PREF_USE_GYRO_BOOL)) {
                CheckBoxPreference pref = (CheckBoxPreference) findPreference(key);
                boolean useGyro = sharedPreferences.getBoolean(key, false);
                pref.setChecked(useGyro);
                CheckBoxPreference screenRotationLock = (CheckBoxPreference) findPreference(KEY_PREF_SCREEN_ROTATION_LOCK_BOOL);
                if (useGyro) {
                    Toast.makeText(getActivity(), "Activating screen rotation lock...", Toast.LENGTH_LONG).show();
                    screenRotationLock.setSummary("Locked because gyroscope is used as controller.");
                } else {
                    Toast.makeText(getActivity(), "Deactivating screen rotation lock...", Toast.LENGTH_LONG).show();
                    screenRotationLock.setSummary(getString(R.string.preferences_screen_rotation_lock_summary));
                }
                screenRotationLock.setChecked(useGyro);
                screenRotationLock.setEnabled(!useGyro);

                SliderPreference gyroAmp = (SliderPreference) findPreference(KEY_PREF_GYRO_AMP);
                gyroAmp.setEnabled(useGyro);
            }

            if (key.equals(KEY_PREF_GYRO_AMP)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mGyroAmpDefaultValue));
            }

            if(key.equals(KEY_PREF_JOYSTICK_SIZE)){
                findPreference(key).setSummary(sharedPreferences.getString(key,mJoystickSizeDefaultValue));
            }

            // Gamepad and button mapping
            if (key.equals(KEY_PREF_RIGHT_ANALOG_X_AXIS)){
                findPreference(key).setSummary(sharedPreferences.getString(key, mRightAnalogXAxisDefaultValue));
            }
            if (key.equals(KEY_PREF_RIGHT_ANALOG_Y_AXIS)){
                findPreference(key).setSummary(sharedPreferences.getString(key, mRightAnalogYAxisDefaultValue));
            }
            if (key.equals(KEY_PREF_LEFT_ANALOG_X_AXIS)){
                findPreference(key).setSummary(sharedPreferences.getString(key, mLeftAnalogXAxisDefaultValue));
            }
            if (key.equals(KEY_PREF_LEFT_ANALOG_Y_AXIS)){
                findPreference(key).setSummary(sharedPreferences.getString(key, mLeftAnalogYAxisDefaultValue));
            }

            if (key.equals(KEY_PREF_SPLITAXIS_YAW_BOOL)) {
                CheckBoxPreference pref = (CheckBoxPreference) findPreference(key);
                pref.setChecked(sharedPreferences.getBoolean(key, false));
                findPreference(KEY_PREF_SPLITAXIS_YAW_LEFT_AXIS).setEnabled(sharedPreferences.getBoolean(key, false));
                findPreference(KEY_PREF_SPLITAXIS_YAW_RIGHT_AXIS).setEnabled(sharedPreferences.getBoolean(key, false));
            }

            if (key.equals(KEY_PREF_SPLITAXIS_YAW_LEFT_AXIS)){
                findPreference(key).setSummary(sharedPreferences.getString(key, mSplitAxisLeftAxisDefaultValue));
            }
            if (key.equals(KEY_PREF_SPLITAXIS_YAW_RIGHT_AXIS)){
                findPreference(key).setSummary(sharedPreferences.getString(key, mSplitAxisRightAxisDefaultValue));
            }
            if (key.equals(KEY_PREF_EMERGENCY_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mEmergencyBtnDefaultValue));
            }
            if (key.equals(KEY_PREF_ROLLTRIM_PLUS_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mRollTrimPlusBtnDefaultValue));
            }
            if (key.equals(KEY_PREF_ROLLTRIM_MINUS_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mRollTrimMinusBtnDefaultValue));
            }
            if (key.equals(KEY_PREF_PITCHTRIM_PLUS_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mPitchTrimPlusBtnDefaultValue));
            }
            if (key.equals(KEY_PREF_PITCHTRIM_MINUS_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mPitchTrimMinusBtnDefaultValue));
            }
            if (key.equals(KEY_PREF_ALT1_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mAlt1BtnDefaultValue));
            }
            if (key.equals(KEY_PREF_ALT2_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mAlt2BtnDefaultValue));
            }
            if (key.equals(KEY_PREF_HOVER_BTN)) {
                findPreference(key).setSummary(sharedPreferences.getString(key, mHoverBtnDefaultValue));
            }

            if (key.equals(KEY_PREF_ALT1_ACTION)) {
                setSummaryArrayString(key, R.string.preferences_alt1_action_defaultValue, R.array.actionEntries, R.array.actionValues);
            }
            if (key.equals(KEY_PREF_ALT2_ACTION)) {
                setSummaryArrayString(key, R.string.preferences_alt2_action_defaultValue, R.array.actionEntries, R.array.actionValues);
            }

            // Advanced flight control settings
            if (key.equals(KEY_PREF_AFC_BOOL)) {
                Preference afcScreenPref = findPreference(KEY_PREF_AFC_SCREEN);
                afcScreenPref.setEnabled(sharedPreferences.getBoolean(key, false));
                if (!sharedPreferences.getBoolean(key, false)) {
                    Toast.makeText(getActivity(), "Resetting to default values:\n"
                                        + "Max roll/pitch angle: " + mMaxRollPitchAngleDefaultValue + "\n"
                                        + "Max yaw angle: " + mMaxYawAngleDefaultValue + "\n"
                                        + "Max thrust: " + mMaxThrustDefaultValue + "\n"
                                        + "Min thrust: " + mMinThrustDefaultValue, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(getActivity(), "You have been warned!", Toast.LENGTH_LONG).show();
                }
            }
            if (key.equals(KEY_PREF_MAX_ROLLPITCH_ANGLE)) {
                findPreference(key).setSummary(sharedPreferences.getString(key,mMaxRollPitchAngleDefaultValue));
            }
            if (key.equals(KEY_PREF_MAX_YAW_ANGLE)) {
                findPreference(key).setSummary(sharedPreferences.getString(key,mMaxYawAngleDefaultValue));
            }
            if (key.equals(KEY_PREF_MAX_THRUST)) {
                findPreference(key).setSummary(sharedPreferences.getString(key,mMaxThrustDefaultValue));
            }
            if (key.equals(KEY_PREF_MIN_THRUST)) {
                findPreference(key).setSummary(sharedPreferences.getString(key,mMinThrustDefaultValue));
            }
            if (key.equals(KEY_PREF_XMODE)) {
                CheckBoxPreference pref = (CheckBoxPreference) findPreference(key);
                pref.setChecked(sharedPreferences.getBoolean(key, false));
            }

            // App settings
            if (key.equals(KEY_PREF_SCREEN_ROTATION_LOCK_BOOL)) {
                CheckBoxPreference pref = (CheckBoxPreference) findPreference(key);
                pref.setChecked(sharedPreferences.getBoolean(key, true));
            }
            if (key.equals(KEY_PREF_IMMERSIVE_MODE_BOOL)) {
                CheckBoxPreference pref = (CheckBoxPreference) findPreference(key);
                pref.setChecked(sharedPreferences.getBoolean(key, false));
            }
            if (key.equals(KEY_PREF_SHOW_CONSOLE_BOOL)) {
                CheckBoxPreference pref = (CheckBoxPreference) findPreference(key);
                pref.setChecked(sharedPreferences.getBoolean(key, false));
            }
        }

        private void setControllerSpecificPreferences() {
            String controllerDefaultValue = getResources().getString(R.string.preferences_controller_defaultValue);
            int controllerIndex = Integer.parseInt(mSharedPreferences.getString(KEY_PREF_CONTROLLER, controllerDefaultValue));
            boolean useGyro = mSharedPreferences.getBoolean(KEY_PREF_USE_GYRO_BOOL, false);
            if (!mNoGyroSensor) {
                findPreference(KEY_PREF_USE_GYRO_BOOL).setEnabled(controllerIndex == 0);
                findPreference(KEY_PREF_GYRO_AMP).setEnabled(controllerIndex == 0 && useGyro);
            }
            findPreference(KEY_PREF_BTN_SCREEN).setEnabled(controllerIndex == 1);
            CheckBoxPreference fullTravel = (CheckBoxPreference)
                    findPreference(KEY_PREF_TOUCH_THRUST_FULL_TRAVEL);
            boolean altitudeHoldActive = mSharedPreferences.getBoolean(
                    KEY_RUNTIME_ALTITUDE_HOLD_ACTIVE, false);
            if (altitudeHoldActive) {
                fullTravel.setPersistent(false);
                fullTravel.setChecked(false);
                fullTravel.setEnabled(false);
            } else {
                fullTravel.setPersistent(true);
                fullTravel.setChecked(mSharedPreferences.getBoolean(
                        KEY_PREF_TOUCH_THRUST_FULL_TRAVEL, true));
                fullTravel.setEnabled(controllerIndex == 0);
            }
            findPreference(KEY_PREF_JOYSTICK_SIZE).setEnabled(controllerIndex == 0);
        }

        private String setInitialSummaryAndReturnDefaultValue(String pKey, int pRDefaultValue) {
            Preference pref = findPreference(pKey);
            String defaultValue = getResources().getString(pRDefaultValue);
            if (pref != null) {
                pref.setSummary(mSharedPreferences.getString(pKey, defaultValue));
            }
            return defaultValue;
        }

        private void setSummaryInt(String key, String pDefaultValue, int pUpperLimit, String pValueName) {
            Preference pref = findPreference(key);
            try {
                int newPrefValue = Integer.parseInt(mSharedPreferences.getString(key, pDefaultValue));
                if (newPrefValue < 0 || newPrefValue > pUpperLimit) {
                    resetPreference(key, pDefaultValue, pValueName + " must be an integer value between 0 and " + pUpperLimit + ".");
                }
            } catch (NumberFormatException nfe) {
                resetPreference(key, pDefaultValue, pValueName + " must be an integer value between 0 and " + pUpperLimit + ".");
            }
            pref.setSummary(mSharedPreferences.getString(key, ""));
        }

        private void setSummaryArray(String key, int pRDefaultValue, int pRArray, int arrayOffset){
            Preference pref = findPreference(key);
            String preDefaultValue = getResources().getString(pRDefaultValue);
            String[] stringArray = getResources().getStringArray(pRArray);
            String keyString = mSharedPreferences.getString(key, preDefaultValue);
            pref.setSummary(stringArray[Integer.parseInt(keyString) + arrayOffset]);
        }

        private void setSummaryArrayString(String key, int pRDefaultValue, int pRArrayEntries, int pRArrayValues){
            Preference pref = findPreference(key);
            String preDefaultValue = getResources().getString(pRDefaultValue);
            String[] stringArrayEntries = getResources().getStringArray(pRArrayEntries);
            String[] stringArrayValues = getResources().getStringArray(pRArrayValues);
            String keyString = mSharedPreferences.getString(key, preDefaultValue);
            for(int i = 0; i < stringArrayValues.length; i++) {
                if (keyString.equals(stringArrayValues[i])) {
                    pref.setSummary(stringArrayEntries[i]);
                }
            }
        }

        private void resetPreference(String pKey, String pDefaultValue, String pErrorMessage) {
            if (pErrorMessage != null) {
                Toast.makeText(getActivity(), pErrorMessage + "\nResetting to default value " + pDefaultValue + ".", Toast.LENGTH_SHORT).show();
            }
            SharedPreferences.Editor editor = mSharedPreferences.edit();
            editor.putString(pKey, pDefaultValue);
            editor.apply();
        }

        private void resetPreference(String pKey, boolean pDefaultValue) {
            SharedPreferences.Editor editor = mSharedPreferences.edit();
            editor.putBoolean(pKey, pDefaultValue);
            editor.apply();
        }

        @Override
        public void onResume() {
            super.onResume();
            getPreferenceScreen().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
            checkGyroSensors();
            setControllerSpecificPreferences();
            int mode = mSharedPreferences.getInt(KEY_RUNTIME_FLIGHT_MODE,
                    PosHoldTelemetry.FLIGHT_MODE_STABILIZE);
            setPdcaLearningVisible(mode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD);
            probeDroneFeaturesForSettings();
        }

        @Override
        public void onPause() {
            getPreferenceScreen().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
            super.onPause();
        }

        private void radioScan() {
            new AsyncTask<Void, Void, ConnectionData[]>() {

                private Exception mException = null;
                private ProgressDialog mProgress;

                @Override
                protected void onPreExecute() {
                    mProgress = ProgressDialog.show(getActivity(), "Radio Scan", "Searching for the Crazyflie...", true, false);
                }

                @Override
                protected ConnectionData[] doInBackground(Void... arg0) {
                    UsbLinkAndroid usbLinkAndroid;
                    Crazyradio crlink = null;
                    try {
                        usbLinkAndroid = new UsbLinkAndroid(getActivity());
                        crlink = new Crazyradio(usbLinkAndroid);
                        if(!usbLinkAndroid.isUsbConnected()) {
                            throw new IllegalArgumentException("Scanning is only supported with Crazyradio.");
                        }
                        boolean useSlowScan = true;
                        float firmwareVersion = usbLinkAndroid.getFirmwareVersion();
                        if(firmwareVersion < 0.5){
                            useSlowScan = true;
                        }
                        return crlink.scanChannels(useSlowScan);
                    } catch(IOException ioe) {
                        mException = ioe;
                        return new ConnectionData[0];
                    } catch(IllegalArgumentException iae) {
                        mException = iae;
                        return new ConnectionData[0];
                    } finally {
                        if (crlink != null) {
                            crlink.disconnect();
                        }
                    }
                }

                @Override
                protected void onPostExecute(ConnectionData[] result) {
                    mProgress.dismiss();

                    if(mException != null) {
                        Toast.makeText(getActivity(), mException.getMessage(), Toast.LENGTH_SHORT).show();
                    } else {
                        if (result != null && result.length > 0) {
                            if(result.length > 1){
                                showSelectConnectionDialog(result);
                            }else{
                                setRadioChannelAndDatarate(result[0].getChannel(), result[0].getDataRate());
                            }
                        } else {
                            Toast.makeText(getActivity(), "No connection found", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            }.execute();
        }

        private void showSelectConnectionDialog(final ConnectionData[] result) {
            SelectConnectionDialogFragment selectConnectionDialogFragment = new SelectConnectionDialogFragment();
            Bundle args = new Bundle();
            String[] crazyflieArray = new String[result.length];
            for(int i = 0; i < result.length; i++){
                crazyflieArray[i] = i + ": Channel " + result[i].getChannel() + ", Data rate " + mDatarateStrings[result[i].getDataRate()];
            }
            args.putStringArray("connection_array", crazyflieArray);
            selectConnectionDialogFragment.setArguments(args);
            selectConnectionDialogFragment.setListener(new SelectCrazyflieDialogListener(){
                @Override
                public void onClick(int which) {
                    setRadioChannelAndDatarate(result[which].getChannel(), result[which].getDataRate());
                }
            });
            selectConnectionDialogFragment.show(getFragmentManager(), "select_crazyflie");
        }

        private void setRadioChannelAndDatarate(int channel, int datarate) {
            if (channel != -1 && datarate != -1) {
                SharedPreferences.Editor editor = mSharedPreferences.edit();
                editor.putString(PreferencesActivity.KEY_PREF_RADIO_CHANNEL, String.valueOf(channel));
                editor.putString(PreferencesActivity.KEY_PREF_RADIO_DATARATE, String.valueOf(datarate));
                editor.apply();

                Toast.makeText(getActivity(),"Channel: " + channel + " Data rate: " + mDatarateStrings[datarate] + "\nSetting preferences...", Toast.LENGTH_SHORT).show();
            }
        }

    }

    public static void setDefaultJoystickSize(Context context) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        if(!sharedPreferences.contains(KEY_PREF_JOYSTICK_SIZE)) {
            String defaultValue = getDefaultJoystickSize(context);
            Log.d(LOG_TAG, "Prefs do NOT contain joystick size. Setting new default: " + defaultValue);

            SharedPreferences.Editor editor = sharedPreferences.edit();
            editor.putString(PreferencesActivity.KEY_PREF_JOYSTICK_SIZE, String.valueOf(defaultValue));
            editor.apply();
        } else {
            Log.d(LOG_TAG, "Prefs already contain joystick size.");
        }
    }

    @TargetApi(Build.VERSION_CODES.HONEYCOMB)
    private void setupActionBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
            final ActionBar actionBar = getActionBar();
            if (actionBar != null) {
                actionBar.setDisplayHomeAsUpEnabled(true);
            }
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
        case android.R.id.home:
            NavUtils.navigateUpFromSameTask(this);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private static String getDefaultJoystickSize(Context context) {
        DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();
        float dpWidth = Math.round((displayMetrics.widthPixels / displayMetrics.density) / 2);
        DisplayMetrics dm = new DisplayMetrics();
        ((Activity) context).getWindowManager().getDefaultDisplay().getMetrics(dm);
        double x = Math.pow(dm.widthPixels/dm.xdpi,2);
        double y = Math.pow(dm.heightPixels/dm.ydpi,2);
        double screenInches = Math.sqrt(x+y);
        double virtThumbstickWidthInches = (screenInches > 5.5) ? 1.7 : 1.5;
        int dpThumbstick = (int) Math.round(virtThumbstickWidthInches * 160);
        int ratio = Math.min((int) Math.round((dpThumbstick / dpWidth) * 100), 100);
        return String.valueOf(ratio);
    }

}
