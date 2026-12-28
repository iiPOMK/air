package com.hisn.app;

import android.app.Activity;
import android.app.Dialog;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A question or explanation that rises from the bottom of the screen. */
final class Sheet {
    final View view;
    final EditText input;
    private final Activity activity;
    private Dialog dialog;
    private boolean sticky;

    Sheet(Activity activity, CharSequence title, CharSequence text) {
        this.activity = activity;
        view = LayoutInflater.from(activity).inflate(R.layout.sheet, null);
        input = view.findViewById(R.id.sheet_input);
        ((TextView) view.findViewById(R.id.sheet_title)).setText(title);
        ((TextView) view.findViewById(R.id.sheet_text)).setText(text);
        view.findViewById(R.id.sheet_primary).setVisibility(View.GONE);
        secondary(activity.getString(R.string.cancel), null);
        view.findViewById(R.id.sheet_outside).setOnClickListener(v -> {
            if (!sticky) close();
        });
        Insets.pad(view.findViewById(R.id.sheet_outside), false, true);
    }

    Sheet input(CharSequence value, int hint) {
        input.setVisibility(View.VISIBLE);
        input.setText(value);
        if (hint != 0) input.setHint(hint);
        return this;
    }

    /** action returns whether the sheet may close. */
    Sheet primary(CharSequence label, Action action) {
        return button(R.id.sheet_primary, label, action);
    }

    Sheet secondary(CharSequence label, Action action) {
        return button(R.id.sheet_secondary, label, action);
    }

    /** Adds a choice; tapping it closes the sheet unless action says otherwise. */
    Sheet choice(CharSequence label, boolean current, Action action) {
        LinearLayout content = view.findViewById(R.id.sheet_content);
        View row = LayoutInflater.from(activity).inflate(R.layout.row, content, false);
        ((TextView) row.findViewById(R.id.row_title)).setText(label);
        row.findViewById(R.id.row_detail).setVisibility(View.GONE);
        row.findViewById(R.id.row_chevron).setVisibility(View.GONE);
        ((android.widget.ImageView) row.findViewById(R.id.row_state))
            .setImageResource(current ? R.drawable.state_done : R.drawable.state_open);
        row.setMinimumHeight(Math.round(52 * activity.getResources().getDisplayMetrics().density));
        row.setOnClickListener(v -> {
            if (action.run()) close();
        });
        content.addView(row);
        return this;
    }

    /** Only a button closes it, so that a stray touch throws no typing away. */
    Sheet sticky() {
        sticky = true;
        return this;
    }

    void error(int text) {
        TextView v = view.findViewById(R.id.sheet_error);
        v.setText(text);
        v.setVisibility(View.VISIBLE);
    }

    void show() {
        dialog = new Dialog(activity, R.style.SheetTheme);
        dialog.setContentView(view);
        dialog.setCancelable(!sticky);
        dialog.getWindow().setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
    }

    void close() {
        if (dialog != null) dialog.dismiss();
    }

    private Sheet button(int id, CharSequence label, Action action) {
        Button b = view.findViewById(id);
        b.setVisibility(View.VISIBLE);
        b.setText(label);
        b.setOnClickListener(v -> {
            if (action == null || action.run()) close();
        });
        return this;
    }

    interface Action {
        boolean run();
    }
}
