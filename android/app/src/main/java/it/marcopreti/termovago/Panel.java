// Base of the panels that slide up from the bottom, as wide as the screen, instead of a window with its own
// borders: they leave what is above visible and close by dragging them down, tapping outside or with the "back" gesture. Whoever
// extends it fills the sheet in content(). If the content is taller than the screen, for example with the phone held sideways,
// the sheet scrolls.
package it.marcopreti.termovago;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

abstract class Panel extends Dialog {

    protected final Activity activity;
    protected LinearLayout sheet;
    private ScrollView shell;             // the visible sheet: background, corners and movement
    private float dragStart;

    Panel(Activity activity) {
        super(activity, R.style.Panel);
        this.activity = activity;
    }

    // Fills the sheet; to change its content later, call clear() first.
    protected abstract void content();

    // The keyboard has appeared or disappeared.
    protected void onKeyboard(boolean open) {
    }

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        sheet = Ui.column(activity);
        sheet.setFocusableInTouchMode(true);   // it takes the focus itself: the keyboard opens only on tapping a field
        sheet.setOnTouchListener(this::drag);
        shell = new ScrollView(activity);
        GradientDrawable background = new GradientDrawable();
        background.setColor(activity.getColor(R.color.background));
        float r = dp(24);
        background.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        shell.setBackground(background);
        shell.setElevation(dp(12));
        shell.setOverScrollMode(View.OVER_SCROLL_NEVER);
        shell.addView(sheet);

        // The window is transparent and covers the screen, with the sheet at the bottom: a tap outside the sheet closes it.
        FrameLayout frame = new FrameLayout(activity);
        frame.setOnClickListener(v -> cancel());
        frame.addView(shell, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        // The panel reaches the very bottom of the screen; the buttons stay above the gesture bar or the keyboard.
        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            int below = insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
            sheet.setPadding(dp(16), dp(10), dp(16), below + dp(16));
            onKeyboard(insets.isVisible(WindowInsets.Type.ime()));
            return WindowInsets.CONSUMED;
        });
        clear();
        content();
        setContentView(frame);

        Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }

    // Removes the content and leaves the handle, which invites dragging.
    protected void clear() {
        sheet.removeAllViews();
        View handle = new View(activity);
        handle.setBackground(Ui.background(activity, R.color.text_secondary));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(4));
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = dp(16);
        sheet.addView(handle, params);
    }

    // Adds a single-line text field to the sheet; "done" on the keyboard counts as the button that confirms it.
    protected EditText field(int hint, String text, int max, Consumer<String> confirm) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setText(text);
        field.setSelection(field.length());
        field.setTextSize(17);
        field.setTextColor(activity.getColor(R.color.text));
        field.setHintTextColor(activity.getColor(R.color.text_secondary));
        field.setBackground(Ui.background(activity, R.color.surface));
        field.setPadding(dp(16), 0, dp(16), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setOnEditorActionListener((v, action, keyEvent) -> {
            confirm.accept(field.getText().toString());
            return true;
        });
        LinearLayout.LayoutParams params = wide(6);
        params.height = dp(54);
        sheet.addView(field, params);
        return field;
    }

    protected TextView label(int text) {
        TextView t = Ui.text(activity, 14, R.color.text_secondary, false);
        t.setText(text);
        return t;
    }

    protected View line() {
        View line = new View(activity);
        line.setBackgroundColor(activity.getColor(R.color.grid));
        LinearLayout.LayoutParams params = wide(28);
        params.height = dp(1);
        line.setLayoutParams(params);
        return line;
    }

    // Full width, the given number of dp from what is above.
    protected LinearLayout.LayoutParams wide(int above) {
        LinearLayout.LayoutParams p = Ui.withMargin(activity);
        p.topMargin = dp(above);
        return p;
    }

    protected int dp(int value) {
        return Ui.dp(activity, value);
    }

    // The panel follows the finger downwards; beyond 80 dp it closes, otherwise it goes back up.
    private boolean drag(View v, MotionEvent e) {
        float displacement = Math.max(0, e.getRawY() - dragStart);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragStart = e.getRawY();
                break;
            case MotionEvent.ACTION_MOVE:
                shell.setTranslationY(displacement);
                break;
            case MotionEvent.ACTION_UP:
                if (displacement > dp(80)) {
                    cancel();
                }
                if (!isShowing()) {
                    break;
                }
                // Goes back up even if the subclass did not let the panel be closed.
                shell.animate().translationY(0);
                break;
            case MotionEvent.ACTION_CANCEL:
                shell.animate().translationY(0);
                break;
            default:
        }
        return true;
    }
}
