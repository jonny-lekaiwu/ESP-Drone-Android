package se.bitcraze.crazyfliecontrol.prefs;

import android.content.Context;
import android.content.res.TypedArray;
import android.preference.Preference;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import com.tinydrone.android.R;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;

/**
 * Created by Da-Jin on 4/18/2015.
 */
public class SliderPreference extends Preference {

    float min, max, setting;
    BigDecimal stepSize;
    int steps;
    private SeekBar slider;
    private TextView indicator;
    MathContext mc;
    boolean round;

    public SliderPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWidgetLayoutResource(R.layout.slider_preference);

        mc = new MathContext(4);

        TypedArray a = context.getTheme().obtainStyledAttributes(attrs, R.styleable.SliderPreference, 0, 0);

        min = a.getFloat(R.styleable.SliderPreference_lowerLimit, 0);
        max = a.getFloat(R.styleable.SliderPreference_upperLimit, 100);
        steps = a.getInt(R.styleable.SliderPreference_steps, (int) max);
        round = a.getBoolean(R.styleable.SliderPreference_wholeNumber, false);
        a.recycle();

        stepSize = BigDecimal.valueOf(max).subtract(BigDecimal.valueOf(min)).divide(BigDecimal.valueOf(steps), mc);
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        LayoutInflater li = (LayoutInflater) getContext().getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        return li.inflate(R.layout.slider_preference, parent, false);
    }

    @Override
    protected void onBindView(View v) {
        super.onBindView(v);
        slider = (SeekBar) v.findViewById(R.id.sliderSetting);
        indicator = (TextView) v.findViewById(R.id.summary);

        ((TextView) v.findViewById(R.id.slider_pref_title)).setText(getTitle());
        slider.setMax(steps);

        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                setting = stepSize.multiply(BigDecimal.valueOf(progress)).add(BigDecimal.valueOf(min)).round(mc).floatValue();
                if (Math.abs(setting) < 1e-4f) setting = 0.0f;
                indicator.setText(displayString());
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                persistString(settingString());
            }
        });

        int initialProgress = Math.max(0, Math.min(steps, Math.round((setting - min) / stepSize.floatValue())));
        slider.setProgress(initialProgress);
        indicator.setText(displayString());
    }

    @Override
    protected void onSetInitialValue(boolean restorePersistedValue, Object defaultValue) {
        super.onSetInitialValue(restorePersistedValue, defaultValue);

        if (restorePersistedValue) {
            try {
                setting = Float.parseFloat(getPersistedString("0"));
            } catch (NumberFormatException e) {
                setting = 0.0f;
            }
        } else {
            setting = defaultValue != null ? Float.parseFloat((String) defaultValue) : 0.0f;
            persistString(settingString());
        }
        setting = Math.max(min, Math.min(max, setting));
    }

    @Override
    protected Object onGetDefaultValue(TypedArray a, int index) {
        return a.getString(index);
    }

    private boolean isTrimDegreeSlider() {
        String key = getKey();
        return PreferencesActivity.KEY_PREF_ROLLTRIM.equals(key)
                || PreferencesActivity.KEY_PREF_PITCHTRIM.equals(key);
    }

    private String settingString() {
        if (round) {
            return (int) setting + "";
        }
        if (isTrimDegreeSlider()) {
            return String.format(Locale.US, "%.1f", setting);
        }
        return setting + "";
    }

    private String displayString() {
        if (isTrimDegreeSlider()) {
            return String.format(Locale.US, "%+.1f°", setting);
        }
        return settingString();
    }

    @Override
    public void setSummary(CharSequence summary) {
        if (summary == null) return;
        try {
            String raw = summary.toString().replace("°", "").trim();
            float parsed = Math.max(min, Math.min(max, Float.parseFloat(raw)));
            setting = parsed;
            if (slider != null) {
                slider.setProgress(Math.max(0, Math.min(steps, Math.round((parsed - min) / stepSize.floatValue()))));
            }
            if (indicator != null) {
                indicator.setText(displayString());
            }
        } catch (NumberFormatException ignored) {
        }
    }
}
