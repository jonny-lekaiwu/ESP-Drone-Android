package com.MobileAnarchy.Android.Widgets.Joystick;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import se.bitcraze.crazyfliecontrol.prefs.PreferencesActivity;

public class JoystickView extends View {
    public static final int INVALID_POINTER_ID = -1;
    private static final String TAG = "JoystickView";

    private boolean isLeft = true;

    private Paint bgPaint;
    private Paint handlePaint;

    private int innerPadding;
    private int bgRadius;
    private int handleRadius;
    private int movementRadius;
    private int handleInnerBoundaries;

    private JoystickMovedListener moveListener;

    // # of pixels movement required between reporting to the listener
    private float moveResolution;

    public final static int AUTO_RETURN_NONE = 0;
    public final static int AUTO_RETURN_CENTER = 1;
    public final static int AUTO_RETURN_BOTTOM = 2;
    private int autoReturnMode;
    private volatile int autoReturnSequenceNum;

    // Max range of movement in user coordinate system
    public final static int CONSTRAIN_BOX = 0;
    public final static int CONSTRAIN_CIRCLE = 1;
    private int movementConstraint;
    private float movementRange;

    public final static int COORDINATE_CARTESIAN = 0; // Regular cartesian coordinates
    public final static int COORDINATE_DIFFERENTIAL = 1; // Uses polar rotation of 45 degrees to calc differential drive parameters
    private int userCoordinateSystem;

    private float prefRatio = 1;

    // Last touch point in view coordinates
    private int pointerId = INVALID_POINTER_ID;
    private float touchX, touchY;

    // Last reported position in view coordinates (allows different reporting sensitivities)
    private float reportX, reportY;

    // Handle center in view coordinates
    private float handleX, handleY;

    // Center of the view in view coordinates
    private int circleCenterX, circleCenterY;

    // Size of the view in view coordinates
    private int dimX, dimY;

    // Cartesian coordinates of last touch point - joystick center is (0,0)
    private int cartX, cartY;

    // Polar coordinates of the touch point from joystick center
    private double radial;
    private double angle;

    // User coordinates of last touch point
    private float userX, userY;

    // Offset co-ordinates (used when touch events are received from parent's coordinate origin)
    private int offsetX;
    private int offsetY;

    private boolean verticalLocked = false;
    private boolean horizontalLocked = false;
    private boolean rejectOuterRingTouchDown = false;

    public JoystickView(Context context) {
        super(context);
        initJoystickView();
    }

    public JoystickView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initJoystickView();
    }

    public JoystickView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        initJoystickView();
    }

    private void initJoystickView() {
        setFocusable(true);

        bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(Color.BLACK);
        bgPaint.setStrokeWidth(2);
        bgPaint.setStyle(Paint.Style.STROKE);

        handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        handlePaint.setColor(Color.GRAY);
        handlePaint.setStrokeWidth(1);
        handlePaint.setAlpha(100);
        handlePaint.setStyle(Paint.Style.FILL_AND_STROKE);

        innerPadding = 10;

        setMovementRange(10);
        setMoveResolution(1.0f);
        setUserCoordinateSystem(COORDINATE_CARTESIAN);
        setAutoReturnToCenter(true);
    }

    public void setAutoReturnToCenter(boolean autoReturnToCenter) {
        this.autoReturnMode = autoReturnToCenter ? AUTO_RETURN_CENTER : AUTO_RETURN_NONE;
    }

    public void setAutoReturnMode(int autoReturnMode) {
        this.autoReturnMode = autoReturnMode;
    }

    public void setRejectOuterRingTouchDown(boolean reject) {
        this.rejectOuterRingTouchDown = reject;
    }

    private void setUserCoordinateSystem(int userCoordinateSystem) {
        if (userCoordinateSystem < COORDINATE_CARTESIAN || movementConstraint > COORDINATE_DIFFERENTIAL) {
            Log.e(TAG, "invalid value for userCoordinateSystem");
        } else {
            this.userCoordinateSystem = userCoordinateSystem;
        }
    }

    public void setMovementConstraint(int movementConstraint) {
        if (movementConstraint < CONSTRAIN_BOX || movementConstraint > CONSTRAIN_CIRCLE) {
            Log.e(TAG, "invalid value for movementConstraint");
        } else {
            this.movementConstraint = movementConstraint;
        }
    }

    public void setMovementRange(float movementRange) {
        this.movementRange = movementRange;
    }

    private void setMoveResolution(float moveResolution) {
        this.moveResolution = moveResolution;
    }

    public void setOnJoystickMovedListener(JoystickMovedListener listener) {
        this.moveListener = listener;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int measuredWidth = measure(widthMeasureSpec);
        int measuredHeight = measure(heightMeasureSpec);
        setMeasuredDimension(measuredWidth, measuredHeight);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);

        int width = getMeasuredWidth();
        int height = getMeasuredHeight();
        int size = Math.min(width, height);

        size = Math.round(size * prefRatio);

        dimX = size;
        dimY = size;

        if (!isLeft && (width > size)) {
            circleCenterX = (width - size) + (size / 2);
            setTouchOffsetX(width - size);
        } else {
            circleCenterX = size / 2;
            setTouchOffsetX(0);
        }
        if (height > size) {
            circleCenterY = (height - size) + (size / 2);
            setTouchOffsetY(height - size);
        } else {
            circleCenterY = size / 2;
            setTouchOffsetY(0);
        }

        bgRadius = dimX / 2 - innerPadding;
        handleRadius = (int) (size * 0.20);
        handleInnerBoundaries = handleRadius;
        float oldMovementRadius = movementRadius;
        movementRadius = (size / 2) - handleInnerBoundaries;
        if (oldMovementRadius != movementRadius) {
            autoReturn(true);
        }
    }

    private int measure(int measureSpec) {
        int specMode = MeasureSpec.getMode(measureSpec);
        int specSize = MeasureSpec.getSize(measureSpec);
        if (specMode == MeasureSpec.UNSPECIFIED) {
            return 200;
        }
        return specSize;
    }

    public void setPreferences(SharedPreferences prefs) {
        prefRatio = Float.parseFloat(prefs.getString(PreferencesActivity.KEY_PREF_JOYSTICK_SIZE, "100"));
        prefRatio /= 100.0f;
        requestLayout();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawCircle(circleCenterX, circleCenterY, bgRadius, bgPaint);

        handleX = touchX + circleCenterX;
        handleY = touchY + circleCenterY;
        canvas.drawCircle(handleX, handleY, handleRadius, handlePaint);
    }

    private void constrainBox() {
        touchX = Math.max(Math.min(touchX, movementRadius), -movementRadius);
        touchY = Math.max(Math.min(touchY, movementRadius), -movementRadius);
    }

    private void constrainCircle() {
        float diffX = touchX;
        float diffY = touchY;
        double radial = Math.sqrt((diffX * diffX) + (diffY * diffY));
        if (radial > movementRadius) {
            touchX = (int) ((diffX / radial) * movementRadius);
            touchY = (int) ((diffY / radial) * movementRadius);
        }
    }

    private void setPointerId(int id) {
        this.pointerId = id;
    }

    private boolean acceptsInitialTouch(float x, float y) {
        if (!(x >= offsetX && x < offsetX + dimX && y >= offsetY && y < offsetY + dimY)) {
            return false;
        }
        if (rejectOuterRingTouchDown && bgRadius > 0) {
            float dx = (x - circleCenterX) / (float) bgRadius;
            float dy = (y - circleCenterY) / (float) bgRadius;
            if (Math.hypot(dx, dy) > 0.65) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        final int action = ev.getAction();
        switch (action & MotionEvent.ACTION_MASK) {
        case MotionEvent.ACTION_MOVE: {
            return processMoveEvent(ev);
        }
        case MotionEvent.ACTION_CANCEL:
        case MotionEvent.ACTION_UP: {
            if (pointerId != INVALID_POINTER_ID) {
                autoReturn(false);
                setPointerId(INVALID_POINTER_ID);
            }
            break;
        }
        case MotionEvent.ACTION_POINTER_UP: {
            if (pointerId != INVALID_POINTER_ID) {
                final int pointerIndex = (action & MotionEvent.ACTION_POINTER_INDEX_MASK) >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                final int pointerId = ev.getPointerId(pointerIndex);
                if (pointerId == this.pointerId) {
                    autoReturn(false);
                    setPointerId(INVALID_POINTER_ID);
                    return true;
                }
            }
            break;
        }
        case MotionEvent.ACTION_DOWN: {
            if (pointerId == INVALID_POINTER_ID) {
                float x = ev.getX();
                float y = ev.getY();
                if (acceptsInitialTouch(x, y)) {
                    setPointerId(ev.getPointerId(0));
                    return true;
                }
            }
            break;
        }
        case MotionEvent.ACTION_POINTER_DOWN: {
            if (pointerId == INVALID_POINTER_ID) {
                final int pointerIndex = (action & MotionEvent.ACTION_POINTER_INDEX_MASK) >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                final int pointerId = ev.getPointerId(pointerIndex);
                float x = ev.getX(pointerIndex);
                float y = ev.getY(pointerIndex);
                if (acceptsInitialTouch(x, y)) {
                    setPointerId(pointerId);
                    return true;
                }
            }
            break;
        }
        }
        return false;
    }

    private boolean processMoveEvent(MotionEvent ev) {
        if (pointerId != INVALID_POINTER_ID) {
            final int pointerIndex = ev.findPointerIndex(pointerId);
            if (pointerIndex < 0) return false;

            float x = ev.getX(pointerIndex);
            touchX = horizontalLocked ? 0 : x - circleCenterX;
            float y = ev.getY(pointerIndex);
            touchY = verticalLocked ? 0 : y - circleCenterY;

            reportOnMoved();
            invalidate();
            return true;
        }
        return false;
    }

    private void reportOnMoved() {
        if (movementConstraint == CONSTRAIN_CIRCLE) {
            constrainCircle();
        } else {
            constrainBox();
        }
        calcUserCoordinates();
        if (moveListener != null) {
            boolean rx = Math.abs(touchX - reportX) >= moveResolution;
            boolean ry = Math.abs(touchY - reportY) >= moveResolution;
            if (rx || ry) {
                this.reportX = touchX;
                this.reportY = touchY;
                moveListener.OnMoved(userX, userY);
            }
        }
    }

    private void calcUserCoordinates() {
        if (movementRadius <= 0) {
            userX = 0;
            userY = 0;
            return;
        }
        cartX = (int) (touchX / movementRadius * movementRange);
        cartY = (int) (touchY / movementRadius * movementRange);

        radial = Math.sqrt((cartX * cartX) + (cartY * cartY));
        angle = Math.atan2(cartY, cartX);

        cartY *= -1;

        if (userCoordinateSystem == COORDINATE_CARTESIAN) {
            userX = cartX / movementRange;
            userY = cartY / movementRange;
        } else if (userCoordinateSystem == COORDINATE_DIFFERENTIAL) {
            userX = cartY + cartX / 4;
            userY = cartY - cartX / 4;

            if (userX < -movementRange) userX = (int) -movementRange;
            if (userX > movementRange) userX = (int) movementRange;
            if (userY < -movementRange) userY = (int) -movementRange;
            if (userY > movementRange) userY = (int) movementRange;
        }
    }

    public void snapToCenterImmediate() {
        pointerId = INVALID_POINTER_ID;
        ++autoReturnSequenceNum;
        touchX = 0;
        touchY = 0;
        reportX = 0;
        reportY = 0;
        userX = 0;
        userY = 0;
        if (moveListener != null) {
            moveListener.OnReleased();
            moveListener.OnReturnedToCenter();
        }
        invalidate();
    }

    public void autoReturn(boolean immediate) {
        if (autoReturnMode != AUTO_RETURN_NONE) {
            final int numberOfFrames = immediate ? 1 : 5;
            final double intervalsX = (0 - touchX) / numberOfFrames;
            final double returnY = autoReturnMode == AUTO_RETURN_BOTTOM ? movementRadius : 0;
            final double intervalsY = (returnY - touchY) / numberOfFrames;

            ++autoReturnSequenceNum;
            final int thisAutoReturnSequence = autoReturnSequenceNum;

            for (int i = 0; i < numberOfFrames; i++) {
                final int j = i;
                postDelayed(new Runnable() {
                    public void run() {
                        if (thisAutoReturnSequence != autoReturnSequenceNum) {
                            return;
                        }

                        touchX += intervalsX;
                        touchY += intervalsY;

                        reportOnMoved();
                        invalidate();

                        if (moveListener != null && j == numberOfFrames - 1) {
                            moveListener.OnReturnedToCenter();
                        }
                    }
                }, i * 40);
            }

            if (moveListener != null) {
                moveListener.OnReleased();
            }
        }
    }

    private void setTouchOffsetX(int x) {
        offsetX = x;
    }

    private void setTouchOffsetY(int y) {
        offsetY = y;
    }

    public boolean isLeft() {
        return isLeft;
    }

    public void setLeft(boolean left) {
        isLeft = left;
    }

    public void setVerticalLocked(boolean locked) {
        this.verticalLocked = locked;
    }

    public boolean isVerticalLocked() {
        return verticalLocked;
    }

    public void setHorizontalLocked(boolean locked) {
        this.horizontalLocked = locked;
    }

    public boolean isHorizontalLocked() {
        return horizontalLocked;
    }
}
