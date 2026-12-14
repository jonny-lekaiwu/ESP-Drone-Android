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

package se.bitcraze.crazyfliecontrol.controller;

import java.util.Locale;

import se.bitcraze.crazyfliecontrol.prefs.PreferencesActivity;
import se.bitcraze.crazyfliecontrol2.MainActivity;
import se.bitcraze.crazyfliecontrol2.PosHoldTelemetry;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.widget.Toast;

import com.tinydrone.android.R;

/**
 * This class encapsulates the common preferences for all types of controllers.
 */
public class Controls {

    private MainActivity mActivity;
    private SharedPreferences mPreferences;

    // Raw input values
    private float mRight_analog_x;
    private float mRight_analog_y;
    private float mLeft_analog_x;
    private float mLeft_analog_y;

    // Trim values in degrees (-5.0° .. +5.0°, step 0.1°, synchronized with Web UI)
    private static final float TRIM_MAX = 5.0f;
    private static final float TRIM_INCREMENTS = 0.1f;
    private float mRollTrim;
    private float mPitchTrim;
    private String mTrimDefaultValue;

    private int mMode; // Controller axis mapping (Mode 1-4)
    private float mDeadzone;

    private int mControllerType;
    private String mControllerTypeDefaultValue;

    private String mAlt1ActionDefaultValue;
    private String mAlt2ActionDefaultValue;
    private String mAlt1Action;
    private String mAlt2Action;

    //Gyro sensor values
    private boolean mUseGyro;
    private int mGyroAmplification;
    private String mGyroAmplificationDefaultValue;
    private boolean mTouchThrustFullTravel;

    private String mModeDefaultValue;
    private String mDeadzoneDefaultValue;

    private boolean mXmode; // determines Crazyflie flight configuration (false = +, true = x)

    //Advanced flight control
    private int mMaxRollPitchAngle;
    private int mMaxYawAngle;
    private int mMaxThrust;
    private int mMinThrust;

    //Advanced flight control default values
    private String mMaxRollPitchAngleDefaultValue;
    private String mMaxYawAngleDefaultValue;
    private String mMaxThrustDefaultValue;
    private String mMinThrustDefaultValue;

    // Live flight mode & assisted phase state synchronized with Web UI
    private volatile int mRuntimeFlightMode = PosHoldTelemetry.FLIGHT_MODE_STABILIZE;
    private volatile int mRuntimePosHoldPhase = PosHoldTelemetry.PHASE_GROUND;
    private volatile boolean mYawLocked = true;

    public Controls(MainActivity activity, SharedPreferences preferences) {
        this.mActivity = activity;
        this.mPreferences = preferences;
    }

    public void setDefaultPreferenceValues(Resources res) {
        mModeDefaultValue = res.getString(R.string.preferences_mode_defaultValue);
        mDeadzoneDefaultValue = res.getString(R.string.preferences_deadzone_defaultValue);

        mTrimDefaultValue = res.getString(R.string.preferences_trim_defaultValue);

        mGyroAmplificationDefaultValue = res.getString(R.string.preferences_gyro_amp_defaultValue);

        mControllerTypeDefaultValue = res.getString(R.string.preferences_controller_defaultValue);

        mAlt1ActionDefaultValue = res.getString(R.string.preferences_alt1_action_defaultValue);
        mAlt2ActionDefaultValue = res.getString(R.string.preferences_alt2_action_defaultValue);

        //Advanced flight control
        mMaxRollPitchAngleDefaultValue = res.getString(R.string.preferences_maxRollPitchAngle_defaultValue);
        mMaxYawAngleDefaultValue = res.getString(R.string.preferences_maxYawAngle_defaultValue);
        mMaxThrustDefaultValue = res.getString(R.string.preferences_maxThrust_defaultValue);
        mMinThrustDefaultValue = res.getString(R.string.preferences_minThrust_defaultValue);
    }

    public void setControlConfig() {
        this.mMode = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MODE, mModeDefaultValue));
        this.mDeadzone = Float.parseFloat(mPreferences.getString(PreferencesActivity.KEY_PREF_DEADZONE, mDeadzoneDefaultValue));

        this.mRollTrim = clampTrimDeg(parseFloatSafe(
                mPreferences.getString(PreferencesActivity.KEY_PREF_ROLLTRIM, mTrimDefaultValue), 0.0f));
        this.mPitchTrim = clampTrimDeg(parseFloatSafe(
                mPreferences.getString(PreferencesActivity.KEY_PREF_PITCHTRIM, mTrimDefaultValue), 0.0f));

        this.mControllerType = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_CONTROLLER, mControllerTypeDefaultValue));

        this.mUseGyro = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_USE_GYRO_BOOL, false);
        this.mGyroAmplification = (int) parseFloatSafe(
                mPreferences.getString(PreferencesActivity.KEY_PREF_GYRO_AMP, mGyroAmplificationDefaultValue), 2.0f);

        this.mTouchThrustFullTravel = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_TOUCH_THRUST_FULL_TRAVEL, true);

        this.mAlt1Action = mPreferences.getString(PreferencesActivity.KEY_PREF_ALT1_ACTION, mAlt1ActionDefaultValue);
        this.mAlt2Action = mPreferences.getString(PreferencesActivity.KEY_PREF_ALT2_ACTION, mAlt2ActionDefaultValue);

        //Advanced flight control
        if (mPreferences.getBoolean(PreferencesActivity.KEY_PREF_AFC_BOOL, false)) {
            this.mMaxRollPitchAngle = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MAX_ROLLPITCH_ANGLE, mMaxRollPitchAngleDefaultValue));
            this.mMaxYawAngle = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MAX_YAW_ANGLE, mMaxYawAngleDefaultValue));
            this.mMaxThrust = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MAX_THRUST, mMaxThrustDefaultValue));
            this.mMinThrust = Integer.parseInt(mPreferences.getString(PreferencesActivity.KEY_PREF_MIN_THRUST, mMinThrustDefaultValue));
            this.mXmode = mPreferences.getBoolean(PreferencesActivity.KEY_PREF_XMODE, false);
        } else {
            this.mMaxRollPitchAngle = Integer.parseInt(mMaxRollPitchAngleDefaultValue);
            this.mMaxYawAngle = Integer.parseInt(mMaxYawAngleDefaultValue);
            this.mMaxThrust = Integer.parseInt(mMaxThrustDefaultValue);
            this.mMinThrust = Integer.parseInt(mMinThrustDefaultValue);
            this.mXmode = false;
        }
    }

    private static float parseFloatSafe(String s, float fallback) {
        if (s == null) return fallback;
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static float clampTrimDeg(float deg) {
        if (Float.isNaN(deg) || Float.isInfinite(deg)) return 0.0f;
        float clamped = Math.max(-TRIM_MAX, Math.min(TRIM_MAX, deg));
        return Math.round(clamped * 10.0f) / 10.0f;
    }

    public void setRuntimeFlightState(int flightMode, int posHoldPhase) {
        this.mRuntimeFlightMode = flightMode;
        this.mRuntimePosHoldPhase = posHoldPhase;
    }

    public int getRuntimeFlightMode() {
        return mRuntimeFlightMode;
    }

    public int getRuntimePosHoldPhase() {
        return mRuntimePosHoldPhase;
    }

    public void setYawLocked(boolean locked) {
        this.mYawLocked = locked;
    }

    public boolean isYawLocked() {
        return mYawLocked;
    }

    public float getRollTrim() {
        return mRollTrim;
    }

    public float getPitchTrim() {
        return mPitchTrim;
    }

    public float getEffectiveRollTrimDeg() {
        // In POSHOLD_MODE (0x02), roll/pitch command velocity (deadzone ±1.2°); never add manual trim.
        return (mRuntimeFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) ? 0.0f : mRollTrim;
    }

    public float getEffectivePitchTrimDeg() {
        return (mRuntimeFlightMode == PosHoldTelemetry.FLIGHT_MODE_POSHOLD) ? 0.0f : mPitchTrim;
    }

    public void increaseTrim(String prefKey) {
        changeTrim(prefKey, true);
    }

    public void decreaseTrim(String prefKey) {
        changeTrim(prefKey, false);
    }

    private void changeTrim(String prefKey, boolean increase) {
        float axis;
        String axisName;
        if (PreferencesActivity.KEY_PREF_ROLLTRIM.equals(prefKey)) {
            axisName = "Roll";
            axis = mRollTrim;
        } else {
            axisName = "Pitch";
            axis = mPitchTrim;
        }

        if (increase && axis < TRIM_MAX) {
            axis += TRIM_INCREMENTS;
        } else if (!increase && axis > -TRIM_MAX) {
            axis -= TRIM_INCREMENTS;
        }
        axis = clampTrimDeg(axis);

        String formatted = String.format(Locale.US, "%.1f", axis);
        setPreference(prefKey, formatted);
        Toast.makeText(mActivity, String.format(Locale.US, "%s微调: %+.1f°", axisName, axis),
                Toast.LENGTH_SHORT).show();

        if (PreferencesActivity.KEY_PREF_ROLLTRIM.equals(prefKey)) {
            mRollTrim = axis;
        } else {
            mPitchTrim = axis;
        }
    }

    private void setPreference(String pKey, String pDefaultValue) {
        SharedPreferences.Editor editor = mPreferences.edit();
        editor.putString(pKey, pDefaultValue);
        editor.apply();
    }

    public void resetAxisValues() {
        mRight_analog_y = 0;
        mRight_analog_x = 0;
        mLeft_analog_y = 0;
        mLeft_analog_x = 0;
    }

    public int getMode() {
        return mMode;
    }

    public float getDeadzone(float axis) {
        if (axis < mDeadzone && axis > mDeadzone * -1) {
            return 0;
        }
        return 1;
    }

    public float getDeadzone() {
        return mDeadzone;
    }

    public int getControllerType() {
        return mControllerType;
    }

    public String getAlt1Action() {
        return mAlt1Action;
    }

    public String getAlt2Action() {
        return mAlt2Action;
    }

    public boolean isUseGyro() {
        return mUseGyro;
    }

    public int getGyroAmplification() {
        return mGyroAmplification;
    }

    public boolean isTouchThrustFullTravel() {
        return mTouchThrustFullTravel;
    }

    public float getRightAnalog_X() {
        return mRight_analog_x;
    }

    public float getRightAnalog_Y() {
        return mRight_analog_y;
    }

    public float getLeftAnalog_X() {
        return mLeft_analog_x;
    }

    public float getLeftAnalog_Y() {
        return mLeft_analog_y;
    }

    public void setRightAnalogX(float right_analog_x) {
        this.mRight_analog_x = right_analog_x;
    }

    public void setRightAnalogY(float right_analog_y) {
        this.mRight_analog_y = right_analog_y;
    }

    public void setLeftAnalogX(float left_analog_x) {
        this.mLeft_analog_x = left_analog_x;
    }

    public void setLeftAnalogY(float left_analog_y) {
        this.mLeft_analog_y = left_analog_y;
    }

    public boolean isXmode() {
        return this.mXmode;
    }

    public int getMaxRollPitchAngle() {
        return mMaxRollPitchAngle;
    }

    public int getMaxYawAngle() {
        return mMaxYawAngle;
    }

    public int getMaxThrust() {
        return mMaxThrust;
    }

    public int getMinThrust() {
        return mMinThrust;
    }

    public float getRollPitchFactor() {
        return getMaxRollPitchAngle();
    }

    public float getYawFactor() {
        return getMaxYawAngle();
    }

    public float getThrustFactor() {
        int addThrust = 0;
        if ((getMaxThrust() - getMinThrust()) < 0) {
            addThrust = 0;
        } else {
            addThrust = (getMaxThrust() - getMinThrust());
        }
        return addThrust;
    }
}
