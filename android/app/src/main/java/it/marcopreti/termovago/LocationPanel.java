// The panel shown before Android asks for the location permission: it says why Termovago needs it and that it goes on reading it with
// the app closed, as Google Play asks. Closing it without continuing asks for nothing; it comes back at the next "Start recording".
package it.marcopreti.termovago;

import android.app.Activity;
import android.widget.Button;
import android.widget.TextView;

final class LocationPanel extends Panel {

    private final Runnable proceed;

    // proceed: asks for the permissions.
    LocationPanel(Activity activity, Runnable proceed) {
        super(activity);
        this.proceed = proceed;
    }

    @Override
    protected void content() {
        TextView explanation = Ui.text(activity, 16, R.color.text, false);
        explanation.setText(R.string.location_explanation);
        sheet.addView(explanation);
        sheet.addView(Ui.privacyLink(activity), wide(4));
        Button proceedButton = Ui.button(activity, true);
        proceedButton.setText(R.string.proceed);
        proceedButton.setOnClickListener(v -> {
            dismiss();
            proceed.run();
        });
        sheet.addView(proceedButton, wide(12));
    }
}
