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

import com.MobileAnarchy.Android.Widgets.Joystick.JoystickMovedListener;
import com.MobileAnarchy.Android.Widgets.Joystick.JoystickView;

/**
 * The TouchController uses the on-screen joysticks to control the roll, pitch, yaw and thrust values.
 *
 * In ALTHOLD_MODE (0x01) and POSHOLD_MODE (0x02), the throttle joystick spring-returns to center
 * (AUTO_RETURN_CENTER, neutral = 32767) just like web_remote.html, while STABILIZE_MODE (0x00)
 * preserves the original manual full-travel / center throttle behavior untouched.
 */
public class TouchController extends AbstractController {

    public static final int ALT_HOLD_STATE_LOCKED = 0;
    public static final int ALT_HOLD_STATE_DESCENDING = 1;
    public static final int ALT_HOLD_STATE_HOLDING = 2;
    public static final int ALT_HOLD_STATE_ASCENDING = 3;

    protected int mMovementRange = 1000;  // "resolution"

    protected JoystickView mJoystickViewLeft;
    protected JoystickView mJoystickViewRight;
    private volatile boolean mAltitudeHoldControl;

    public TouchController(Controls controls, MainActivity activity, JoystickView joystickviewLeft, JoystickView joystickviewRight) {
        super(controls, activity);
        this.mJoystickViewLeft = joystickviewLeft;
        this.mJoystickViewRight = joystickviewRight;
        this.mJoystickViewLeft.setMovementRange(mMovementRange);
        this.mJoystickViewRight.setMovementRange(mMovementRange);
        updateAutoReturnMode();
    }

    private void updateAutoReturnMode() {
        if (mAltitudeHoldControl) {
            // Synchronized with Web UI: in both ALTHOLD_MODE and POSHOLD_MODE,
            // both joysticks spring-return to center (throttle center = 32767).
            this.mJoystickViewLeft.setAutoReturnMode(JoystickView.AUTO_RETURN_CENTER);
            this.mJoystickViewLeft.autoReturn(true);
            this.mJoystickViewRight.setAutoReturnMode(JoystickView.AUTO_RETURN_CENTER);
            this.mJoystickViewRight.autoReturn(true);
            return;
        }
        this.mJoystickViewLeft.setAutoReturnMode(isLeftAnalogFullTravelThrust()
                ? JoystickView.AUTO_RETURN_BOTTOM : JoystickView.AUTO_RETURN_CENTER);
        this.mJoystickViewLeft.autoReturn(true);
        this.mJoystickViewRight.setAutoReturnMode(isRightAnalogFullTravelThrust()
                ? JoystickView.AUTO_RETURN_BOTTOM : JoystickView.AUTO_RETURN_CENTER);
        this.mJoystickViewRight.autoReturn(true);
    }

    public void setAltitudeHoldControl(boolean enabled) {
        boolean changed = (mAltitudeHoldControl != enabled);
        mAltitudeHoldControl = enabled;
        if (changed) {
            mControls.resetAxisValues();
            updateAutoReturnMode();
            updateFlightData();
        }
    }

    public void centerSticksImmediate() {
        mControls.resetAxisValues();
        if (mJoystickViewLeft != null) {
            if (mAltitudeHoldControl) {
                mJoystickViewLeft.snapToCenterImmediate();
            } else {
                mJoystickViewLeft.autoReturn(true);
            }
        }
        if (mJoystickViewRight != null) {
            if (mAltitudeHoldControl) {
                mJoystickViewRight.snapToCenterImmediate();
            } else {
                mJoystickViewRight.autoReturn(true);
            }
        }
        updateFlightData();
    }

    public void setOuterRingPalmRejection(boolean enabled) {
        if (mJoystickViewLeft != null) {
            mJoystickViewLeft.setRejectOuterRingTouchDown(enabled);
        }
        if (mJoystickViewRight != null) {
            mJoystickViewRight.setRejectOuterRingTouchDown(enabled);
        }
    }

    public void lockAltitudeHoldAfterLanding() {
        if (!mAltitudeHoldControl) return;
        centerSticksImmediate();
    }

    public float getAltitudeHoldThrustAbsolute() {
        if (!mAltitudeHoldControl) return 0.0f;
        return getAssistedThrustAbsolute();
    }

    public boolean isAltitudeHoldCentered() {
        if (!mAltitudeHoldControl) return false;
        return Math.abs(getRawThrustAxisInput()) <= mControls.getDeadzone();
    }

    public int getAltitudeHoldDisplayState() {
        if (!mAltitudeHoldControl) return ALT_HOLD_STATE_LOCKED;
        float input = getRawThrustAxisInput();
        if (input < -mControls.getDeadzone()) return ALT_HOLD_STATE_DESCENDING;
        if (input > mControls.getDeadzone()) return ALT_HOLD_STATE_ASCENDING;
        return ALT_HOLD_STATE_HOLDING;
    }

    @Override
    public void enable() {
        super.enable();
        this.mJoystickViewLeft.setOnJoystickMovedListener(_listenerLeft);
        this.mJoystickViewRight.setOnJoystickMovedListener(_listenerRight);
        updateAutoReturnMode();
    }

    @Override
    public void disable() {
        mControls.setRightAnalogY(0);
        mControls.setRightAnalogX(0);
        mControls.setLeftAnalogY(0);
        mControls.setLeftAnalogX(0);
        this.mJoystickViewLeft.setOnJoystickMovedListener(null);
        this.mJoystickViewRight.setOnJoystickMovedListener(null);
        super.disable();
    }

    public String getControllerName() {
        return "touch controller";
    }

    private JoystickMovedListener _listenerRight = new JoystickMovedListener() {

        @Override
        public void OnMoved(float pan, float tilt) {
            if (!mAltitudeHoldControl && isRightAnalogFullTravelThrust()) {
                tilt = (tilt + 1.0f) / 2.0f;
            }
            mControls.setRightAnalogY(tilt);
            mControls.setRightAnalogX(pan);
            updateFlightData();
        }

        @Override
        public void OnReleased() {
            mControls.setRightAnalogY(0);
            mControls.setRightAnalogX(0);
            updateFlightData();
        }

        @Override
        public void OnReturnedToCenter() {
            mControls.setRightAnalogY(0);
            mControls.setRightAnalogX(0);
            updateFlightData();
        }
    };

    private JoystickMovedListener _listenerLeft = new JoystickMovedListener() {

        @Override
        public void OnMoved(float pan, float tilt) {
            if (!mAltitudeHoldControl && isLeftAnalogFullTravelThrust()) {
                tilt = (tilt + 1.0f) / 2.0f;
            }
            mControls.setLeftAnalogY(tilt);
            mControls.setLeftAnalogX(pan);
            updateFlightData();
        }

        @Override
        public void OnReleased() {
            mControls.setLeftAnalogY(0);
            mControls.setLeftAnalogX(0);
            updateFlightData();
        }

        @Override
        public void OnReturnedToCenter() {
            mControls.setLeftAnalogY(0);
            mControls.setLeftAnalogX(0);
            updateFlightData();
        }
    };

    public boolean isThrustRightAnalog() {
        return (mControls.getMode() == 1 || mControls.getMode() == 3);
    }

    public boolean isLeftAnalogFullTravelThrust() {
        return mControls.isTouchThrustFullTravel() && !isThrustRightAnalog();
    }

    public boolean isRightAnalogFullTravelThrust() {
        return mControls.isTouchThrustFullTravel() && isThrustRightAnalog();
    }
}
