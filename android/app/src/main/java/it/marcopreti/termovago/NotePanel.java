// The "Note how it feels" panel, which opens while recording. The most common notes are saved with a single tap, because it is
// used while walking and perhaps with gloves on; for the rest there is a free text field, which can also be dictated with the
// keyboard. It hands the text to whoever opens it (MainActivity), which has already noted the time and position of the moment it
// was opened.
package it.marcopreti.termovago;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.function.Consumer;

final class NotePanel extends Panel {

    private static final int MAX_TEXT = 200;   // characters
    private static final int[][] READY_MADE = {
            {R.string.colder, R.string.warmer}, {R.string.humid_air, R.string.wind}};

    private final Consumer<String> save;
    private View readyMade;

    NotePanel(Activity activity, Consumer<String> save) {
        super(activity);
        this.save = save;
    }

    @Override
    protected void onKeyboard(boolean open) {
        readyMade.setVisibility(open ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void content() {
        LinearLayout block = Ui.column(activity);
        block.addView(label(R.string.note_ready_made));
        for (int[] line : READY_MADE) {
            LinearLayout r = new LinearLayout(activity);
            for (int text : line) {
                Button b = Ui.button(activity, false);
                b.setText(text);
                b.setOnClickListener(v -> confirm(activity.getString(text)));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                params.setMarginStart(r.getChildCount() == 0 ? 0 : dp(12));
                r.addView(b, params);
            }
            block.addView(r, wide(10));
        }
        block.addView(line());
        sheet.addView(block);
        readyMade = block;

        sheet.addView(label(R.string.note_free_text), wide(20));
        EditText field = field(R.string.note_example, null, MAX_TEXT, this::confirm);
        Button button = Ui.button(activity, true);
        button.setText(R.string.save);
        button.setOnClickListener(v -> confirm(field.getText().toString()));
        sheet.addView(button, wide(12));
    }

    private void confirm(String text) {
        if (!text.isBlank()) {
            save.accept(text);
            dismiss();
        }
    }
}
