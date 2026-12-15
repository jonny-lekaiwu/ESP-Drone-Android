package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Dynamic rounded battery gauge matching web_remote.html .bat-svg (26x14 viewBox,
 * proportional inner fill bar, green >= 3.60V, amber 3.40-3.59V, coral red < 3.40V).
 */
public class BatteryMeterView extends View {

    private float mFillFraction = 0.0f; // 0.0 (disconnected) .. 1.0 (full)
    private int mFillColor = 0xFF69E68D;

    private final Paint mOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    public BatteryMeterView(Context context) {
        super(context);
        init();
    }

    public BatteryMeterView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BatteryMeterView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mOutlinePaint.setStyle(Paint.Style.STROKE);
        mOutlinePaint.setColor(0xDBFFFFFF); // rgba(255,255,255,0.86)

        mCapPaint.setStyle(Paint.Style.FILL);
        mCapPaint.setColor(0xD1FFFFFF); // rgba(255,255,255,0.82)

        mFillPaint.setStyle(Paint.Style.FILL);
        mFillPaint.setColor(mFillColor);
    }

    public void setVoltage(float voltage) {
        if (Float.isNaN(voltage) || Float.isInfinite(voltage) || voltage <= 0.0f) {
            mFillFraction = 0.0f;
            mFillColor = 0xFF69E68D;
            invalidate();
            return;
        }
        float pct = (voltage - 3.30f) / (4.15f - 3.30f);
        mFillFraction = Math.max(0.12f, Math.min(1.0f, pct));
        if (voltage < 3.40f) {
            mFillColor = 0xFFFF6961;
        } else if (voltage < 3.60f) {
            mFillColor = 0xFFFFD166;
        } else {
            mFillColor = 0xFF69E68D;
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Map 26x14 coordinate space cleanly to view bounds
        float sx = w / 26.0f;
        float sy = h / 14.0f;
        float s = Math.min(sx, sy);
        float ox = (w - 26.0f * s) * 0.5f;
        float oy = (h - 14.0f * s) * 0.5f;

        mOutlinePaint.setStrokeWidth(Math.max(1.5f, 1.5f * s));
        mRect.set(ox + 1.0f * s, oy + 1.5f * s, ox + 22.0f * s, oy + 12.5f * s);
        canvas.drawRoundRect(mRect, 2.5f * s, 2.5f * s, mOutlinePaint);

        mRect.set(ox + 23.2f * s, oy + 4.5f * s, ox + 25.0f * s, oy + 9.5f * s);
        canvas.drawRoundRect(mRect, 1.0f * s, 1.0f * s, mCapPaint);

        if (mFillFraction > 0.001f) {
            mFillPaint.setColor(mFillColor);
            float fillW = 17.0f * mFillFraction * s;
            mRect.set(ox + 3.0f * s, oy + 3.5f * s, ox + 3.0f * s + fillW, oy + 10.5f * s);
            canvas.drawRoundRect(mRect, 1.2f * s, 1.2f * s, mFillPaint);
        }
    }
}
