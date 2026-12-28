package com.hisn.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

/** The full-screen reminder. Building it is separate from showing it, so the app can preview it. */
final class Cover {
    enum Kind {
        /** An adult site was opened. */
        SITE(20, R.string.cover_site, R.string.cover_site_hint, R.string.cover_site_done),
        /** Indecent pictures were seen in an app, which has been closed. */
        PICTURE(10, R.string.cover_picture, R.string.cover_picture_hint, R.string.cover_picture_done),
        /** The same in a feed, where the person did not choose what came next. */
        FEED(5, R.string.cover_picture, R.string.cover_feed_hint, R.string.cover_feed_done),
        /** The fortress is locked but its VPN is down. */
        REPAIR(0, R.string.cover_repair, R.string.cover_repair_hint, R.string.cover_repair_done);

        final int seconds;
        final int title;
        final int hint;
        final int done;

        Kind(int seconds, int title, int hint, int done) {
            this.seconds = seconds;
            this.title = title;
            this.hint = hint;
            this.done = done;
        }
    }

    final View view;
    private final Kind kind;
    private int secondsLeft;

    /** Pass onFalseAlarm as null to leave that button out. */
    Cover(Context context, Store store, Kind kind, Runnable onDone, Runnable onFalseAlarm) {
        this.kind = kind;
        secondsLeft = kind.seconds;
        view = LayoutInflater.from(context).inflate(R.layout.cover, null);
        ((SceneView) view.findViewById(R.id.scene)).setView(store.nextView(Scene.VIEWS));
        text(R.id.title).setText(kind.title);
        text(R.id.hint).setText(kind.hint);

        String[] verses = context.getResources().getStringArray(R.array.verses);
        String[] verse = verses[store.nextVerse(verses.length)].split("\\|");
        text(R.id.verse).setText(verse[0]);
        text(R.id.verse_source).setText(verse[1]);

        String reason = store.reason();
        boolean showReason = !reason.isEmpty() && kind != Kind.REPAIR && kind != Kind.FEED;
        view.findViewById(R.id.reason_box).setVisibility(showReason ? View.VISIBLE : View.GONE);
        text(R.id.reason).setText(reason);

        view.findViewById(R.id.done).setOnClickListener(v -> onDone.run());
        View alarm = view.findViewById(R.id.false_alarm);
        alarm.setVisibility(onFalseAlarm == null ? View.GONE : View.VISIBLE);
        if (onFalseAlarm != null) alarm.setOnClickListener(v -> onFalseAlarm.run());
        tick();
    }

    /** Call once a second. */
    void tick() {
        Button done = view.findViewById(R.id.done);
        boolean ready = secondsLeft <= 0;
        done.setEnabled(ready);
        done.setAlpha(ready ? 1 : .88f);
        done.setText(ready ? view.getContext().getString(kind.done)
            : view.getContext().getString(R.string.cover_wait, String.valueOf(secondsLeft)));
        secondsLeft--;
    }

    private TextView text(int id) {
        return view.findViewById(id);
    }
}
