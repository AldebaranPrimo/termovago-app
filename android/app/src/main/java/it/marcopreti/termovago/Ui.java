// The pieces with which the activities build their interface in code: texts, buttons, cards and sizes, all with the colours of
// colors.xml. A single place, so that the screens stay consistent with each other.
package it.marcopreti.termovago;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class Ui {

    private Ui() {
    }

    // Sets a scrolling column as the content of the activity, and returns it to be filled.
    static LinearLayout scrollingColumn(Activity a) {
        // Since Android 15 the app is drawn edge to edge: with fitsSystemWindows the system applies the phone's bars as padding
        // of the outer container; our own margins therefore go on the inner one.
        ScrollView outer = new ScrollView(a);
        outer.setFitsSystemWindows(true);
        LinearLayout root = column(a);
        int m = dp(a, 16);
        root.setPadding(m, m, m, m);
        outer.addView(root);
        a.setContentView(outer);
        return root;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    // Large button with rounded corners: primary (coloured) or secondary (grey).
    static Button button(Context c, boolean primary) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setTextSize(primary ? 18 : 15);
        b.setMinHeight(dp(c, 56));
        b.setBackground(background(c, primary ? R.color.accent : R.color.secondary));
        b.setStateListAnimator(null);
        b.setTextColor(c.getColor(primary ? R.color.on_accent : R.color.text));
        return b;
    }

    // Header of a whole screen: the arrow to go back, and next to it the title, which takes up the rest
    // of the row. Android's "back" gesture is not enough: it is not visible, and people cannot tell how to get out.
    static LinearLayout header(Activity a, TextView title) {
        return header(a, title, a::finish);
    }

    // As above, for when going back does not mean closing the activity.
    static LinearLayout header(Activity a, View title, Runnable back) {
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton arrow = new ImageButton(a);
        arrow.setImageResource(R.drawable.ic_back);
        arrow.setImageTintList(ColorStateList.valueOf(a.getColor(R.color.text)));
        arrow.setContentDescription(a.getString(R.string.back));
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(a.getColor(R.color.secondary));
        arrow.setBackground(round);
        arrow.setOnClickListener(v -> back.run());
        int side = dp(a, 48);
        header.addView(arrow, new LinearLayout.LayoutParams(side, side));
        title.setPadding(dp(a, 12), 0, dp(a, 12), 0);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    // Small button with just the icon, without a background, to go to the right of the title in a header.
    static ImageButton icon(Activity a, int drawing, int description, Runnable action) {
        ImageButton b = new ImageButton(a);
        b.setImageResource(drawing);
        b.setImageTintList(ColorStateList.valueOf(a.getColor(R.color.text)));
        b.setContentDescription(a.getString(description));
        TypedValue shadow = new TypedValue();   // the circle visible while touching
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, shadow, true);
        b.setBackgroundResource(shadow.resourceId);
        b.setOnClickListener(v -> action.run());
        int side = dp(a, 44);
        b.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        return b;
    }

    static GradientDrawable background(Context c, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c.getColor(color));
        g.setCornerRadius(dp(c, 16));
        return g;
    }

    static TextView text(Context c, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(c.getColor(color));
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    // Full width, with the gap from what is above.
    static LinearLayout.LayoutParams withMargin(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, 12);
        return p;
    }

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    // A small underlined text that opens a web page.
    static TextView webLink(Activity a, int text, String address) {
        TextView link = text(a, 13, R.color.text_secondary, false);
        link.setText(text);
        link.setPaintFlags(link.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        link.setPadding(0, dp(a, 10), 0, dp(a, 10));
        link.setOnClickListener(v -> a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address))));
        return link;
    }

    // The privacy policy, on the website: one page with every language, opened at the app's own.
    static TextView privacyLink(Activity a) {
        return webLink(a, R.string.privacy_policy, BuildConfig.PAGE + "/privacy#" + a.getString(R.string.language));
    }
}
