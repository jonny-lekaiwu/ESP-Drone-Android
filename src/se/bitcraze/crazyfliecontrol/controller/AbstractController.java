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

import se.bitcraze.crazyfliecontrol2.MainActivity;
import se.bitcraze.crazyfliecontrol2.PosHoldTelemetry;

/**
 * The AbstractController implements the basic methods of IController class
 */
public abstract class AbstractController implements IController {

    protected Controls mControls;
    protected boolean mIsDisabled;
    protected MainActivity mActivity;

    protected static final int MAX_THRUST = 65000;
    protected static final float MIN_TARGET_HEIGHT = 0.1f; // 10cm
    protected static final float MAX_TARGET_HEIGHT = 1.0f; // 100cm
    public static final float INITIAL_TARGET_HEIGHT = 0.4f; // 40cm
    protected float targetHeight = INITIAL_TARGET_HEIGHT;

    public AbstractController(Controls controls, MainActivity activity) {
        mControls = controls;
        mActivity = activity;
    }

    public void enable() {
        mIsDisabled = false;
    }

    public void disable() {
        mIsDisabled = true;
    }

    public boolean isDisabled() {
        return mIsDisabled;
    }

    public String getControllerName() {
        return "unknown controller";
    }

    public void updateFlightData() {
        mActivity.updateFlightData();
    }

    protected float getRawThrustAxisInput() {
        return (mControls.getMode() == 1 || mControls.getMode() == 3)
                ? mControls.getRightAnalog_Y() : mControls.getLeftAnalog_Y();
    }

    protected float getRawYawAxisInput() {
        return (mControls.getMode() == 1 || mControls.getMode() == 2)
                ? mControls.getLeftAnalog_X() : mControls.getRightAnalog_X();
    }

    /*
     * Thrust value in percent (used in the UI)
     */
    public float getThrust() {
        int mode = mControls.getRuntimeFlightMode();
        if (PosHoldTelemetry.isAssistedMode(mode)) {
            int assisted = getAssistedThrustAbsolute();
            return (assisted / 65535.0f) * 100.0f;
        }
        float thrust = getRawThrustAxisInput();
        if (thrust > mControls.getDeadzone()) {
            return mControls.getMinThrust() + (thrust * mControls.getThrustFactor());
        }
        return 0;
    }

    /*
     * Absolute thrust value (gets sent to the Crazyflie in manual STABILIZE_MODE)
     */
    public float getThrustAbsolute() {
        int mode = mControls.getRuntimeFlightMode();
        if (PosHoldTelemetry.isAssistedMode(mode)) {
            return getAssistedThrustAbsolute();
        }
        float thrust = getThrust();
        if (thrust > 0) {
            return thrust / 100 * MAX_THRUST;
        }
        return 0;
    }

    public int getAssistedThrustAbsolute() {
        return PosHoldTelemetry.computeAssistedThrust(
                getRawThrustAxisInput(), PosHoldTelemetry.ALT_HOLD_DEFAULT_DEADZONE);
    }

    public float getRawStickRollDeg() {
        float roll = (mControls.getMode() == 1 || mControls.getMode() == 2)
                ? mControls.getRightAnalog_X() : mControls.getLeftAnalog_X();
        if (PosHoldTelemetry.isAssistedMode(mControls.getRuntimeFlightMode())) {
            // 100% identical to web_remote.html (state.roll = normalizedX * 15):
            // zero client step deadzone; firmware applies smooth continuous 0.08 deadzone in PosHold.
            return Math.max(-15.0f, Math.min(15.0f, roll * 15.0f));
        }
        return roll * mControls.getDeadzone(roll) * mControls.getRollPitchFactor();
    }

    public float getRawStickPitchDeg() {
        float pitch = (mControls.getMode() == 1 || mControls.getMode() == 3)
                ? mControls.getLeftAnalog_Y() : mControls.getRightAnalog_Y();
        if (PosHoldTelemetry.isAssistedMode(mControls.getRuntimeFlightMode())) {
            // 100% identical to web_remote.html: smooth linear 0..15 deg without 10% step lurch.
            return Math.max(-15.0f, Math.min(15.0f, pitch * 15.0f));
        }
        return pitch * mControls.getDeadzone(pitch) * mControls.getRollPitchFactor();
    }

    public float getRoll() {
        int mode = mControls.getRuntimeFlightMode();
        float stickDeg = getRawStickRollDeg();
        if (PosHoldTelemetry.isAssistedMode(mode)) {
            return PosHoldTelemetry.clampAssistedAngleDeg(
                    stickDeg, mControls.getRollTrim(), mode, mControls.getRuntimePosHoldPhase());
        }
        float maxAngle = Math.max(15.0f, mControls.getRollPitchFactor());
        return Math.max(-maxAngle, Math.min(maxAngle, stickDeg + mControls.getEffectiveRollTrimDeg()));
    }

    public float getPitch() {
        int mode = mControls.getRuntimeFlightMode();
        float stickDeg = getRawStickPitchDeg();
        if (PosHoldTelemetry.isAssistedMode(mode)) {
            return PosHoldTelemetry.clampAssistedAngleDeg(
                    stickDeg, mControls.getPitchTrim(), mode, mControls.getRuntimePosHoldPhase());
        }
        float maxAngle = Math.max(15.0f, mControls.getRollPitchFactor());
        return Math.max(-maxAngle, Math.min(maxAngle, stickDeg + mControls.getEffectivePitchTrimDeg()));
    }

    public float getYaw() {
        float yaw = getRawYawAxisInput();
        int mode = mControls.getRuntimeFlightMode();
        if (PosHoldTelemetry.isAssistedMode(mode)) {
            return PosHoldTelemetry.computeAssistedYawDegS(
                    yaw, getRawThrustAxisInput(),
                    mControls.isYawLocked(), mControls.getRuntimePosHoldPhase(), 90.0f);
        }
        if (mControls.isYawLocked()) {
            return 0.0f;
        }
        float maxYaw = (mActivity != null && mActivity.isCarefreeMode())
                ? 360.0f : mControls.getYawFactor();
        return yaw * maxYaw * mControls.getDeadzone(yaw);
    }

    public float getTargetHeight() {
        return targetHeight;
    }

    public void setTargetHeight(float th) {
        this.targetHeight = th;
    }

    public boolean isHover() {
        return false;
    }
}
