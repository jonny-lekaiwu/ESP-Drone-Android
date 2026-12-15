package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * DPI-independent vector HUD icons matching web_remote.html SVG glyphs (Link, Phone-Rotate, Gear, Checkbox)
 * with 100% compatibility back to minSdkVersion 14 without aapt2 vector-rasterizer quirks.
 */
public class HudIconView extends View {

    public static final int ICON_LINK = 0;
    public static final int ICON_ROTATE_PHONE = 1;
    public static final int ICON_GEAR = 2;
    public static final int ICON_CHECKBOX = 3;
    public static final int ICON_YAW_ROTATE = 4;

    private int mIconType = ICON_LINK;
    private int mStrokeColor = Color.argb(235, 255, 255, 255);
    private boolean mChecked = false;

    private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPath = new Path();

    public HudIconView(Context context) {
        super(context);
        init();
    }

    public HudIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public HudIconView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mStrokePaint.setStyle(Paint.Style.STROKE);
        mStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        mStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        mFillPaint.setStyle(Paint.Style.FILL);
    }

    public void setIconType(int iconType) {
        if (mIconType != iconType) {
            mIconType = iconType;
            invalidate();
        }
    }

    public void setIconColor(int color) {
        if (mStrokeColor != color) {
            mStrokeColor = color;
            invalidate();
        }
    }

    public void setCheckedState(boolean checked) {
        if (mChecked != checked) {
            mChecked = checked;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = Math.min(w, h);
        float ox = (w - s) * 0.5f;
        float oy = (h - s) * 0.5f;

        canvas.save();
        canvas.translate(ox, oy);

        switch (mIconType) {
            case ICON_LINK:
                drawLinkIcon(canvas, s);
                break;
            case ICON_ROTATE_PHONE:
                drawRotatePhoneIcon(canvas, s);
                break;
            case ICON_GEAR:
                drawGearIcon(canvas, s);
                break;
            case ICON_CHECKBOX:
                drawCheckboxIcon(canvas, s);
                break;
            case ICON_YAW_ROTATE:
                drawYawRotateIcon(canvas, s);
                break;
            default:
                break;
        }
        canvas.restore();
    }

    private void drawLinkIcon(Canvas canvas, float s) {
        mStrokePaint.setColor(mStrokeColor);
        mStrokePaint.setStrokeWidth(Math.max(1.8f, s * 0.105f));

        canvas.save();
        canvas.rotate(-45f, s * 0.5f, s * 0.5f);
        float linkW = s * 0.36f;
        float linkH = s * 0.24f;
        float cy = s * 0.5f;

        mRect.set(s * 0.14f, cy - linkH * 0.5f, s * 0.14f + linkW, cy + linkH * 0.5f);
        canvas.drawRoundRect(mRect, linkH * 0.5f, linkH * 0.5f, mStrokePaint);

        mRect.set(s * 0.50f, cy - linkH * 0.5f, s * 0.50f + linkW, cy + linkH * 0.5f);
        canvas.drawRoundRect(mRect, linkH * 0.5f, linkH * 0.5f, mStrokePaint);

        canvas.drawLine(s * 0.39f, cy, s * 0.61f, cy, mStrokePaint);
        canvas.restore();
    }

    private void drawRotatePhoneIcon(Canvas canvas, float s) {
        mStrokePaint.setColor(mStrokeColor);
        mStrokePaint.setStrokeWidth(Math.max(1.7f, s * 0.092f));

        // Central rounded phone body
        mRect.set(s * 0.28f, s * 0.16f, s * 0.72f, s * 0.84f);
        float rx = s * 0.09f;
        canvas.drawRoundRect(mRect, rx, rx, mStrokePaint);

        // Top-left & bottom-right curved rotation arrows
        mRect.set(s * 0.10f, s * 0.10f, s * 0.90f, s * 0.90f);
        canvas.drawArc(mRect, 185f, 45f, false, mStrokePaint);
        canvas.drawArc(mRect, 5f, 45f, false, mStrokePaint);

        mPath.reset();
        mPath.moveTo(s * 0.10f, s * 0.23f);
        mPath.lineTo(s * 0.23f, s * 0.23f);
        mPath.lineTo(s * 0.23f, s * 0.36f);
        canvas.drawPath(mPath, mStrokePaint);

        mPath.reset();
        mPath.moveTo(s * 0.90f, s * 0.77f);
        mPath.lineTo(s * 0.77f, s * 0.77f);
        mPath.lineTo(s * 0.77f, s * 0.64f);
        canvas.drawPath(mPath, mStrokePaint);
    }

    private void drawYawRotateIcon(Canvas canvas, float s) {
        mStrokePaint.setColor(mStrokeColor);
        mStrokePaint.setStrokeWidth(Math.max(1.7f, s * 0.095f));

        // Horizontal 3D yaw-rotation elliptical arc + dual arrowheads + center heading dot
        mRect.set(s * 0.14f, s * 0.30f, s * 0.86f, s * 0.78f);
        canvas.drawArc(mRect, 345f, 210f, false, mStrokePaint);

        mPath.reset();
        mPath.moveTo(s * 0.14f, s * 0.40f);
        mPath.lineTo(s * 0.14f, s * 0.56f);
        mPath.lineTo(s * 0.30f, s * 0.56f);
        canvas.drawPath(mPath, mStrokePaint);

        mPath.reset();
        mPath.moveTo(s * 0.86f, s * 0.40f);
        mPath.lineTo(s * 0.86f, s * 0.56f);
        mPath.lineTo(s * 0.70f, s * 0.56f);
        canvas.drawPath(mPath, mStrokePaint);

        mFillPaint.setColor(mStrokeColor);
        canvas.drawCircle(s * 0.50f, s * 0.48f, Math.max(1.4f, s * 0.075f), mFillPaint);
    }

    private void drawGearIcon(Canvas canvas, float s) {
        mStrokePaint.setColor(mStrokeColor);
        float sw = Math.max(1.8f, s * 0.095f);
        mStrokePaint.setStrokeWidth(sw);

        float cx = s * 0.5f;
        float cy = s * 0.5f;
        float innerR = s * 0.155f;
        float bodyR = s * 0.31f;
        float toothOuter = s * 0.42f;

        canvas.drawCircle(cx, cy, innerR, mStrokePaint);
        canvas.drawCircle(cx, cy, bodyR, mStrokePaint);

        for (int i = 0; i < 8; i++) {
            double ang = (i * Math.PI) / 4.0;
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            canvas.drawLine(
                    cx + cos * bodyR,
                    cy + sin * bodyR,
                    cx + cos * toothOuter,
                    cy + sin * toothOuter,
                    mStrokePaint);
        }
    }

    private void drawCheckboxIcon(Canvas canvas, float s) {
        float inset = s * 0.08f;
        mRect.set(inset, inset, s - inset, s - inset);
        float rx = s * 0.26f;

        if (mChecked) {
            mFillPaint.setColor(0xFF36C86B);
            canvas.drawRoundRect(mRect, rx, rx, mFillPaint);

            mStrokePaint.setColor(Color.WHITE);
            mStrokePaint.setStrokeWidth(Math.max(2.0f, s * 0.115f));
            mPath.reset();
            mPath.moveTo(s * 0.27f, s * 0.52f);
            mPath.lineTo(s * 0.44f, s * 0.69f);
            mPath.lineTo(s * 0.74f, s * 0.33f);
            canvas.drawPath(mPath, mStrokePaint);
        } else {
            mFillPaint.setColor(0xFF303841);
            canvas.drawRoundRect(mRect, rx, rx, mFillPaint);

            mStrokePaint.setColor(0xFF7B858F);
            mStrokePaint.setStrokeWidth(Math.max(1.8f, s * 0.10f));
            canvas.drawRoundRect(mRect, rx, rx, mStrokePaint);
        }
    }
}
