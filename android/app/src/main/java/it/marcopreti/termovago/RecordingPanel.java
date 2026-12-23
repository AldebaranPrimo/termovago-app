// The panel that slides up from the bottom in the map and the chart, to give the recording a title, read its weather, make a link
// to it, share it or delete it: separate blocks, because they have nothing to do with each other. The confirmation of the
// deletion appears in the same panel. It only deals with appearance: what to do is decided by whoever opens it (TrackActivity).
// Movement and closing are in Panel.
package it.marcopreti.termovago;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.ZoneId;
import java.util.List;
import java.util.function.Consumer;

final class RecordingPanel extends Panel {

    private static final int MAX_TITLE = 60;   // characters

    private final String title;
    private final String date;
    private final boolean inProgress;
    private final List<String> weather;
    private final TripLink link;
    private final Consumer<String> save;
    private final Runnable createLink;
    private final Consumer<TripLink> sendLink;
    private final Consumer<TripLink> deleteLink;
    private final Runnable share;
    private final Runnable delete;

    private View otherBlocks;   // sharing and deletion; null while asking for confirmation

    // title is null if the recording has none: the confirmation then calls it by its date. If it is in progress it cannot be
    // deleted or turned into a link. weather holds the start and end lines, ready to show, none if missing. link is null if there
    // is no valid one. save receives the text typed, even if empty; delete is called only after the confirmation.
    RecordingPanel(Activity activity, String title, String date, boolean inProgress, List<String> weather,
            TripLink link, Consumer<String> save, Runnable createLink, Consumer<TripLink> sendLink,
            Consumer<TripLink> deleteLink, Runnable share, Runnable delete) {
        super(activity);
        this.title = title;
        this.date = date;
        this.inProgress = inProgress;
        this.weather = weather;
        this.link = link;
        this.save = save;
        this.createLink = createLink;
        this.sendLink = sendLink;
        this.deleteLink = deleteLink;
        this.share = share;
        this.delete = delete;
    }

    // While the title is being typed the rest disappears: it is unrelated, and would take room from the map.
    @Override
    protected void onKeyboard(boolean open) {
        if (otherBlocks != null) {
            otherBlocks.setVisibility(open ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    protected void content() {
        sheet.addView(label(R.string.title_heading));
        EditText field = field(R.string.no_title, title, MAX_TITLE, this::confirmTitle);
        Button button = Ui.button(activity, true);
        button.setText(R.string.save);
        button.setOnClickListener(v -> confirmTitle(field.getText().toString()));
        sheet.addView(button, wide(12));

        LinearLayout blocks = Ui.column(activity);
        if (!weather.isEmpty()) {
            blocks.addView(line());
            blocks.addView(label(R.string.weather), wide(24));
            for (String line : weather) {
                TextView text = Ui.text(activity, 15, R.color.text, false);
                text.setText(line);
                blocks.addView(text, wide(6));
            }
            // The licence of the data requires the link next to where they are shown.
            TextView source = Ui.text(activity, 13, R.color.text_secondary, false);
            source.setText(R.string.weather_source);
            source.setPaintFlags(source.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            source.setOnClickListener(v -> activity.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))));
            blocks.addView(source, wide(6));
        }
        if (!inProgress) {
            linkBlock(blocks);
        }
        blocks.addView(line());
        blocks.addView(label(R.string.sharing), wide(24));
        blocks.addView(button(R.string.share, share), wide(6));

        blocks.addView(line());
        blocks.addView(label(R.string.deletion), wide(24));
        if (inProgress) {
            TextView explanation = Ui.text(activity, 15, R.color.text, false);
            explanation.setText(R.string.delete_while_recording);
            blocks.addView(explanation, wide(6));
        } else {
            Button deleteButton = Ui.button(activity, false);
            deleteButton.setText(R.string.delete_recording);
            deleteButton.setTextColor(activity.getColor(R.color.error));
            GradientDrawable outline = Ui.background(activity, android.R.color.transparent);
            outline.setStroke(dp(2), activity.getColor(R.color.error));
            deleteButton.setBackground(outline);
            deleteButton.setOnClickListener(v -> showConfirmation());
            blocks.addView(deleteButton, wide(6));
        }
        sheet.addView(blocks);
        otherBlocks = blocks;
    }

    // The link to the page for the PC: if there is none it can be created, if there is one it can be sent again or deleted.
    private void linkBlock(LinearLayout blocks) {
        blocks.addView(line());
        blocks.addView(label(R.string.link), wide(24));
        TextView explanation = Ui.text(activity, 15, R.color.text, false);
        blocks.addView(explanation, wide(6));
        if (link == null) {
            explanation.setText(R.string.link_explanation);
            blocks.addView(button(R.string.create_link, createLink), wide(12));
            return;
        }
        explanation.setText(activity.getString(R.string.link_active, link.address(BuildConfig.PAGE),
                Language.date(activity, "d MMMM yyyy").format(link.expiry.atZone(ZoneId.systemDefault()))));
        explanation.setTextIsSelectable(true);
        blocks.addView(button(R.string.send_link, () -> sendLink.accept(link)), wide(12));
        if (link.canBeDeleted()) {
            blocks.addView(button(R.string.delete_link, () -> deleteLink.accept(link)), wide(12));
        }
    }

    // A secondary button that closes the panel and then acts.
    private Button button(int text, Runnable action) {
        Button b = Ui.button(activity, false);
        b.setText(text);
        b.setOnClickListener(v -> {
            dismiss();
            action.run();
        });
        return b;
    }

    // Second content, in place of the first: the deletion cannot be undone, so the panel asks and says which recording it is.
    private void showConfirmation() {
        otherBlocks = null;
        clear();
        TextView question = Ui.text(activity, 20, R.color.text, true);
        question.setText(activity.getString(R.string.delete_question, title == null ? date : title));
        sheet.addView(question);
        TextView notice = Ui.text(activity, 15, R.color.text_secondary, false);
        notice.setText(R.string.delete_warning);
        sheet.addView(notice, wide(6));
        Button yes = Ui.button(activity, true);
        yes.setText(R.string.delete_forever);
        yes.setBackground(Ui.background(activity, R.color.error));
        yes.setOnClickListener(v -> {
            dismiss();
            delete.run();
        });
        sheet.addView(yes, wide(20));
        Button no = Ui.button(activity, false);
        no.setText(R.string.cancel);
        no.setOnClickListener(v -> {
            clear();
            content();
        });
        sheet.addView(no, wide(12));
    }

    private void confirmTitle(String text) {
        save.accept(text);
        dismiss();
    }
}
