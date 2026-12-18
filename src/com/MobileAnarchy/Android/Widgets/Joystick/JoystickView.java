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

/**
 * Translucent frosted-glass virtual joystick synchronized visually and kinematically
 * with web_remote.html (.stick + .knob) while preserving 100% of Crazyflie TouchController,
 * GyroscopeController, Mode 1-4, and outer-ring palm rejection behavior.
 */
public class JoystickView extends View {
    public static final int INVALID_POINTER_ID = -1;
    private static final String TAG = "JoystickView";

    private boolean isLeft = true;

    private Paint bgFillPaint;
    private Paint bgInnerGlowPaint;
    private Paint bgStrokePaint;
    private Paint handleShadowPaint;
    private Paint handleFillPaint;
    private Paint handleStrokePaint;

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
    private int movementConstraint = CONSTRAIN_CIRCLE;
    private float movementRange;

    public final static int COORDINATE_CARTESIAN = 0;
    public final static int COORDINATE_DIFFERENTIAL = 1;
    private int userCoordinateSystem;

    private float prefRatio = 1.0f;

    // Last touch point in view coordinates
    private int pointerId = INVALID_POINTER_ID;
    private float touchX, touchY;

    // Last reported position in view coordinates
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

    // Offset coordinates
    private int offsetX;
    private int offsetY;

    private boolean verticalLocked = false;
    private boolean horizontalLocked = false;
    private boolean rejectOuterRingTouchDown = false;
    private boolean hasTouchAnchor = false;
    private float touchAnchorX = 0f;
    private float touchAnchorY = 0f;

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
        float density = getResources().getDisplayMetrics().density;

        // Web UI .stick: background rgba(255,255,255,0.08), border 1.6dp rgba(255,255,255,0.62)
        bgFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgFillPaint.setStyle(Paint.Style.FILL);
        bgFillPaint.setColor(Color.argb(21, 255, 255, 255));

        bgInnerGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgInnerGlowPaint.setStyle(Paint.Style.STROKE);
        bgInnerGlowPaint.setStrokeWidth(Math.max(2.0f, 3.0f * density));
        bgInnerGlowPaint.setColor(Color.argb(16, 255, 255, 255));

        bgStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgStrokePaint.setStyle(Paint.Style.STROKE);
        bgStrokePaint.setStrokeWidth(Math.max(1.6f, 1.6f * density));
        bgStrokePaint.setColor(Color.argb(158, 255, 255, 255));

        // Web UI .knob: 28% diameter, background rgba(226,232,238,0.56), border 1.5dp rgba(255,255,255,0.78)
        handleShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        handleShadowPaint.setStyle(Paint.Style.FILL);
        handleShadowPaint.setColor(Color.argb(56, 0, 0, 0));

        handleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        handleFillPaint.setStyle(Paint.Style.FILL);
        handleFillPaint.setColor(Color.argb(143, 226, 232, 238));

        handleStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        handleStrokePaint.setStyle(Paint.Style.STROKE);
        handleStrokePaint.setStrokeWidth(Math.max(1.5f, 1.5f * density));
        handleStrokePaint.setColor(Color.argb(199, 255, 255, 255));

        innerPadding = Math.max(4, Math.round(4.0f * density));

        setMovementConstraint(CONSTRAIN_CIRCLE);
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
        int baseSize = Math.min(width, height);
        int size = Math.max(64, Math.min(baseSize, Math.round(baseSize * prefRatio)));

        dimX = size;
        dimY = size;

        circleCenterX = width / 2;
        circleCenterY = height / 2;
        setTouchOffsetX((width - size) / 2);
        setTouchOffsetY((height - size) / 2);

        bgRadius = Math.max(24, dimX / 2 - innerPadding);
        // 28% knob-to-ring ratio & 0.78R travel matching web_remote.html
        handleRadius = Math.max(10, Math.round(bgRadius * 0.28f));
        handleInnerBoundaries = handleRadius;
        float oldMovementRadius = movementRadius;
        movementRadius = Math.max(12, Math.round(bgRadius * 0.76f));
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
        try {
            prefRatio = Float.parseFloat(prefs.getString(PreferencesActivity.KEY_PREF_JOYSTICK_SIZE, "100")) / 100.0f;
        } catch (Exception ignored) {
            prefRatio = 1.0f;
        }
        // Keep frosted ring well-proportioned across legacy 78%..100% defaults
        if (prefRatio < 0.55f) prefRatio = 0.55f;
        if (prefRatio > 1.0f) prefRatio = 1.0f;
        requestLayout();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bgRadius <= 0) return;

        canvas.drawCircle(circleCenterX, circleCenterY, bgRadius, bgFillPaint);
        float glowR = Math.max(4f, bgRadius - bgInnerGlowPaint.getStrokeWidth() * 0.6f);
        canvas.drawCircle(circleCenterX, circleCenterY, glowR, bgInnerGlowPaint);
        canvas.drawCircle(circleCenterX, circleCenterY, bgRadius, bgStrokePaint);

        handleX = touchX + circleCenterX;
        handleY = touchY + circleCenterY;
        float shadowDy = Math.max(1.5f, handleRadius * 0.10f);
        canvas.drawCircle(handleX, handleY + shadowDy, handleRadius + 1.0f, handleShadowPaint);
        canvas.drawCircle(handleX, handleY, handleRadius, handleFillPaint);
        canvas.drawCircle(handleX, handleY, handleRadius, handleStrokePaint);
    }

    private void constrainBox() {
        touchX = Math.max(Math.min(touchX, movementRadius), -movementRadius);
        touchY = Math.max(Math.min(touchY, movementRadius), -movementRadius);
    }

    private void constrainCircle() {
        float diffX = touchX;
        float diffY = touchY;
        double r = Math.sqrt((diffX * diffX) + (diffY * diffY));
        if (r > movementRadius && r > 0.0) {
            touchX = (float) ((diffX / r) * movementRadius);
            touchY = (float) ((diffY / r) * movementRadius);
        }
    }

    private void setPointerId(int id) {
        this.pointerId = id;
    }

    private boolean acceptsInitialTouch(float x, float y) {
        if (bgRadius <= 0) return false;
        float dx = (x - circleCenterX) / (float) bgRadius;
        float dy = (y - circleCenterY) / (float) bgRadius;
        double dist = Math.hypot(dx, dy);
        if (dist > 1.08) {
            return false;
        }
        if (rejectOuterRingTouchDown && dist > 0.65) {
            return false;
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
                    hasTouchAnchor = false;
                    autoReturn(false);
                    setPointerId(INVALID_POINTER_ID);
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (pointerId != INVALID_POINTER_ID) {
                    final int pointerIndex = (action & MotionEvent.ACTION_POINTER_INDEX_MASK) >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                    final int pid = ev.getPointerId(pointerIndex);
                    if (pid == this.pointerId) {
                        hasTouchAnchor = false;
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
                        if (!isLeft) {
                            /* Anchor right stick at initial touch point so thumb touchdown never jolts roll/pitch. */
                            hasTouchAnchor = true;
                            touchAnchorX = x;
                            touchAnchorY = y;
                        } else {
                            hasTouchAnchor = false;
                        }
                        processMoveEvent(ev);
                        return true;
                    }
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (pointerId == INVALID_POINTER_ID) {
                    final int pointerIndex = (action & MotionEvent.ACTION_POINTER_INDEX_MASK) >> MotionEvent.ACTION_POINTER_INDEX_SHIFT;
                    final int pid = ev.getPointerId(pointerIndex);
                    float x = ev.getX(pointerIndex);
                    float y = ev.getY(pointerIndex);
                    if (acceptsInitialTouch(x, y)) {
                        setPointerId(pid);
                        if (!isLeft) {
                            hasTouchAnchor = true;
                            touchAnchorX = x;
                            touchAnchorY = y;
                        } else {
                            hasTouchAnchor = false;
                        }
                        processMoveEvent(ev);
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

            float originX = (!isLeft && hasTouchAnchor) ? touchAnchorX : circleCenterX;
            float originY = (!isLeft && hasTouchAnchor) ? touchAnchorY : circleCenterY;
            float x = ev.getX(pointerIndex);
            touchX = horizontalLocked ? 0 : x - originX;
            float y = ev.getY(pointerIndex);
            touchY = verticalLocked ? 0 : y - originY;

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
        if (locked && touchX != 0) {
            touchX = 0;
            invalidate();
        }
    }

    public boolean isHorizontalLocked() {
        return horizontalLocked;
    }
}
