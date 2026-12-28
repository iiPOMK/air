package com.hisn.app;

import android.view.View;

/** Keeps content clear of the status and navigation bars. */
final class Insets {
    private Insets() {}

    @SuppressWarnings("deprecation") // the replacement needs Android 11
    static void pad(View v, boolean top, boolean bottom) {
        int start = v.getPaddingTop();
        int end = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener((view, i) -> {
            view.setPadding(view.getPaddingLeft(), start + (top ? i.getSystemWindowInsetTop() : 0),
                view.getPaddingRight(), end + (bottom ? i.getSystemWindowInsetBottom() : 0));
            return i;
        });
    }
}
