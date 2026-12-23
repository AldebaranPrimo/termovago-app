// The chart of a recording at full screen, with the phone held either way: upright the time is compressed, sideways it is spread
// out. Two fingers zoom in on the time, one scrolls. It also works while recording. Three buttons choose between temperature,
// feels-like temperature and humidity. An icon leads to the map of the same recording.
package it.marcopreti.termovago;

import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class ChartActivity extends TrackActivity {

    private ChartView chart;
    private TextView notice;   // only if there is nothing to draw
    private LinearLayout choices;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        LinearLayout root = Ui.column(this);
        // Besides the phone's bars, this avoids the camera cutout, which ends up on one side when the phone is held sideways.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var m = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(m.left, m.top, m.right, m.bottom);
            return WindowInsets.CONSUMED;
        });
        int m = Ui.dp(this, 16);
        LinearLayout header = header(R.drawable.ic_map, R.string.go_to_map, MapActivity.class);
        header.setPadding(m, m / 2, m / 2, 0);
        root.addView(header);
        choices = new LinearLayout(this);
        choices.setPadding(m, m / 2, m, 0);
        for (Quantity g : Quantity.values()) {
            Button b = Ui.button(this, false);
            b.setText(g.name);
            b.setTextSize(13);   // "Temperature" must fit in a third of the screen
            b.setMinHeight(0);
            b.setMinimumHeight(0);
            b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(v -> choose(g));
            LinearLayout.LayoutParams measure = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
            measure.setMarginStart(g.ordinal() == 0 ? 0 : m / 2);
            choices.addView(b, measure);
        }
        root.addView(choices);
        notice = Ui.text(this, 15, R.color.text, false);
        notice.setPadding(m, m / 2, m, 0);
        notice.setVisibility(View.GONE);
        root.addView(notice);
        chart = new ChartView(this, true);
        root.addView(chart, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        choose(Quantity.TEMPERATURE);
    }

    private void choose(Quantity g) {
        for (int i = 0; i < choices.getChildCount(); i++) {
            Button b = (Button) choices.getChildAt(i);
            boolean selected = i == g.ordinal();
            b.setBackground(Ui.background(this, selected ? R.color.accent : R.color.secondary));
            b.setTextColor(getColor(selected ? R.color.on_accent : R.color.text));
        }
        chart.show(g);
    }

    @Override
    protected void show(Track t) {
        notice.setText(R.string.no_readings);
        notice.setVisibility(t.readings.isEmpty() ? View.VISIBLE : View.GONE);
        chart.show(t);
        chart.showNotes(notes());
    }

    @Override
    protected void unreadable() {
        notice.setText(R.string.unreadable);
        notice.setVisibility(View.VISIBLE);
    }
}
