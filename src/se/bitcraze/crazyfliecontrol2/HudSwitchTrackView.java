package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Frosted Settings Modal pill switch track (34dp x 20dp, green #36C86B when checked,
 * slate gray rgba(110,120,132,0.65) when unchecked, 14dp white circular thumb)
 * matching web_remote.html .track 1-to-1 across all Android OEM ROMs.
 */
public class HudSwitchTrackView extends View {

    private boolean mChecked = false;
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    public HudSwitchTrackView(Context context) {
        super(context);
        init();
    }

    public HudSwitchTrackView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public HudSwitchTrackView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mTrackPaint.setStyle(Paint.Style.FILL);
        mThumbPaint.setStyle(Paint.Style.FILL);
        mThumbPaint.setColor(Color.WHITE);
    }

    public void setChecked(boolean checked) {
        if (mChecked != checked) {
            mChecked = checked;
            invalidate();
        }
    }

    public boolean isChecked() {
        return mChecked;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        mTrackPaint.setColor(mChecked ? 0xFF36C86B : 0xA66E7884);
        mRect.set(0f, 0f, w, h);
        float r = h * 0.5f;
        canvas.drawRoundRect(mRect, r, r, mTrackPaint);

        float pad = h * 0.15f;
        float thumbR = (h - pad * 2.0f) * 0.5f;
        float cx = mChecked ? (w - pad - thumbR) : (pad + thumbR);
        float cy = h * 0.5f;
        canvas.drawCircle(cx, cy, thumbR, mThumbPaint);
    }
}
