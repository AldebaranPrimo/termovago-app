// The panel that slides up from the bottom in the list of recordings, to export them all to a file or import them from one: two
// separate blocks. The same panel, opened with a waiting message, says that work is in progress and then how it went: until the
// work is over it does not close. It only deals with appearance: what to do is decided by whoever opens it (RecordingsActivity).
package it.marcopreti.termovago;

import android.app.Activity;
import android.widget.Button;
import android.widget.TextView;

final class DataPanel extends Panel {

    private final boolean inProgress;
    private final boolean empty;
    private final Runnable export;
    private final Runnable import_all;
    private final int waiting;   // the message to show while working; 0 in the panel with the two blocks
    private boolean working;

    // The two blocks. During a recording (inProgress) neither can be done; without recordings (empty) only importing is possible.
    DataPanel(Activity activity, boolean inProgress, boolean empty, Runnable export, Runnable import_all) {
        super(activity);
        this.inProgress = inProgress;
        this.empty = empty;
        this.export = export;
        this.import_all = import_all;
        this.waiting = 0;
    }

    // The wait, until finished().
    DataPanel(Activity activity, int waiting) {
        super(activity);
        this.inProgress = false;
        this.empty = false;
        this.export = null;
        this.import_all = null;
        this.waiting = waiting;
        this.working = true;
    }

    @Override
    protected void content() {
        if (waiting != 0) {
            caption(activity.getString(waiting), 0);
            return;
        }
        if (inProgress) {
            caption(activity.getString(R.string.data_while_recording), 0);
            return;
        }
        sheet.addView(label(R.string.export_heading));
        caption(activity.getString(empty ? R.string.nothing_to_export : R.string.export_explanation), 6);
        if (!empty) {
            button(R.string.export, false, export);
        }
        sheet.addView(line());
        sheet.addView(label(R.string.import_heading), wide(24));
        caption(activity.getString(R.string.import_explanation), 6);
        button(R.string.import_all, false, import_all);
    }

    // The work is over: in place of the waiting message comes how it went, until the user closes the panel.
    void finished(String result) {
        working = false;
        clear();
        caption(result, 0);
        button(R.string.close, true, () -> {
        });
    }

    // The tap outside the sheet, the drag and the "back" gesture all come through here.
    @Override
    public void cancel() {
        if (!working) {
            super.cancel();
        }
    }

    private void caption(String text, int above) {
        TextView t = Ui.text(activity, 16, R.color.text, false);
        t.setText(text);
        sheet.addView(t, wide(above));
    }

    private void button(int text, boolean primary, Runnable action) {
        Button b = Ui.button(activity, primary);
        b.setText(text);
        b.setOnClickListener(v -> {
            dismiss();
            action.run();
        });
        sheet.addView(b, wide(12));
    }
}
