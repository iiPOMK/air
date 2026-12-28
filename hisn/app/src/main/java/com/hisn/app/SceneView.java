package com.hisn.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Picture;
import android.util.AttributeSet;
import android.view.View;

/** Shows the fortress, or one of the reminder views once setView was called. */
public class SceneView extends View {
    private final Scene scene = new Scene();
    private Picture picture;
    private int view = -1;
    private int hour = 12;
    private int level;
    private float progress;

    public SceneView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    void setView(int kind) {
        view = kind;
        redraw();
    }

    void setFortress(int hour, int level, float progress) {
        if (hour == this.hour && level == this.level && progress == this.progress) return;
        this.hour = hour;
        this.level = level;
        this.progress = progress;
        redraw();
    }

    private void redraw() {
        picture = null;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        picture = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (picture == null) {
            picture = new Picture();
            Canvas c = picture.beginRecording(getWidth(), getHeight());
            if (view >= 0) scene.view(c, getWidth(), getHeight(), view);
            else scene.fortress(c, getWidth(), getHeight(), hour, level, progress);
            picture.endRecording();
        }
        canvas.drawPicture(picture);
    }
}
