package com.hisn.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import java.util.Calendar;
import java.util.Random;

/** Draws the app's pictures: the fortress that grows with the streak, and the reminder views. */
final class Scene {
    /** Number of different reminder views. */
    static final int VIEWS = 6;

    /** The reminder views sit this much higher, so that the buttons cover only the ground. */
    private static final float[] LIFT = {.14f, .07f, .08f, .05f, .15f, .12f};
    private static final int[] GROUND =
        {0xff0a1628, 0xff5a2430, 0xff141a3c, 0xff0b3b4c, 0xff8f7f78, 0xff827564};

    // Sky colours from top to horizon.
    private static final int[] NIGHT = {0xff0b1a3a, 0xff1b3a6b, 0xff4a6a9a};
    private static final int[] FAJR = {0xff1d2f63, 0xff6f6fa8, 0xfff2b48c};
    private static final int[] DAY = {0xff2f7fc4, 0xff7fb9e0, 0xffe6f1ea};
    private static final int[] MAGHRIB = {0xff3a2a63, 0xffb8506a, 0xfffbb35a};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Canvas c;
    private float w;
    private float h;
    private float u; // drawing unit: a hundredth of the shorter side

    private void begin(Canvas canvas, float width, float height) {
        c = canvas;
        w = width;
        h = height;
        u = Math.min(width, height) / 100f;
        solid();
        p.setShader(null);
    }

    // ---- fortress -------------------------------------------------------------------------

    static int[] sky(int hour) {
        return hour < 4 || hour >= 20 ? NIGHT : hour < 7 ? FAJR : hour < 16 ? DAY : MAGHRIB;
    }

    /**
     * The fortress on its hill. Everything up to level is built; the next part stands as far as
     * progress (0 to 1) says, inside a dashed outline of what is still to come.
     */
    void fortress(Canvas canvas, float width, float height, int hour, int level, float progress) {
        begin(canvas, width, height);
        int[] sky = sky(hour);
        boolean dark = sky == NIGHT;
        sky(sky, h);
        if (dark) {
            stars(7, h * .6f, 70);
            crescent(w * .14f, h * .43f, 6 * u);
        } else {
            glow(sky == DAY ? w * .12f : w * .16f, sky == DAY ? h * .45f : h * .66f, 8 * u,
                sky == DAY ? 0xfffff6d8 : 0xffffe2a0);
        }
        float ground = h * .83f;
        ridge(ground - 17 * u, 9 * u, 3, mix(sky[2], sky[1], .45f));
        ridge(ground - 8 * u, 6 * u, 11, mix(sky[1], 0xff3b3a4a, .45f));
        hill(ground, dark ? 0xff2c3a4e : sky == DAY ? 0xff8a7a58 : 0xff5a4450);

        int stone = dark ? 0xffa9977f : sky == DAY ? 0xffe3c391 : sky == FAJR ? 0xffcfa98d : 0xffe0a673;
        for (int part = 0; part <= Math.min(level, 5); part++) part(part, ground, stone, 1, false);
        if (level < 5) {
            part(level + 1, ground, stone, progress, false);
            part(level + 1, ground, dark ? 0xb3ffffff : 0xccffffff, 1, true);
        }
        fill(shade(dark ? 0xff2c3a4e : sky == DAY ? 0xff8a7a58 : 0xff5a4450, .82f));
        c.drawRect(0, ground + 8 * u, w, h, p);
    }

    /** One stage of the building; share is how much of its height already stands. */
    private void part(int part, float ground, int stone, float share, boolean outline) {
        if (share <= 0) return;
        float x = w / 2;
        switch (part) {
            case 0 -> block(x - 35 * u, ground - 4 * u, 70 * u, 6 * u, stone, .86f, share, outline, false);
            case 1 -> block(x - 31 * u, ground - 18 * u, 62 * u, 14 * u, stone, 1, share, outline, true);
            case 2 -> gate(x, ground - 4 * u, stone, share, outline);
            case 3 -> {
                block(x - 37 * u, ground - 31 * u, 13 * u, 28 * u, stone, .95f, share, outline, true);
                block(x + 24 * u, ground - 31 * u, 13 * u, 28 * u, stone, .9f, share, outline, true);
                if (share == 1 && !outline) {
                    window(x - 30.5f * u, ground - 22 * u);
                    window(x + 30.5f * u, ground - 22 * u);
                }
            }
            case 4 -> {
                block(x - 14 * u, ground - 40 * u, 28 * u, 18.5f * u, stone, .92f, share, outline, true);
                if (share == 1 && !outline) {
                    window(x - 7 * u, ground - 32 * u);
                    window(x, ground - 32 * u);
                    window(x + 7 * u, ground - 32 * u);
                }
            }
            default -> {
                dome(x, ground - 41 * u, 9 * u, outline ? stone : 0xff1f6f78, share, outline);
                if (share == 1 && !outline) {
                    flag(x - 30.5f * u, ground - 33 * u);
                    flag(x + 30.5f * u, ground - 33 * u);
                }
            }
        }
    }

    private void block(float x, float y, float width, float height, int stone, float tone,
            float share, boolean outline, boolean battlements) {
        if (outline) {
            dashes(stone);
            path.rewind();
            path.addRect(x, y, x + width, y + height, Path.Direction.CW);
            c.drawPath(path, p);
            solid();
            return;
        }
        float course = 2.3f * u;
        int courses = Math.round(height / course);
        int standing = Math.max(1, Math.round(courses * share));
        course = height / courses;
        Random random = new Random(Math.round(x + y));
        for (int row = 0; row < standing; row++) {
            float top = y + height - (row + 1) * course;
            float brick = 5.2f * u;
            for (float bx = x - (row % 2) * brick / 2; bx < x + width; bx += brick) {
                float left = Math.max(x, bx);
                float right = Math.min(x + width, bx + brick);
                if (right - left < .2f * u) continue;
                fill(shade(stone, tone * (.93f + .1f * random.nextFloat())));
                c.drawRect(left, top, right + .5f, top + course + .5f, p);
                fill(0x22000000); // the joint
                c.drawRect(left, top + course - .28f * u, right, top + course, p);
                c.drawRect(right - .28f * u, top, right, top + course, p);
            }
        }
        if (battlements && standing == courses) {
            fill(shade(stone, tone * 1.02f));
            int teeth = Math.round(width / (2.7f * u)) | 1;
            float t = width / teeth;
            for (int i = 0; i < teeth; i += 2) {
                c.drawRect(x + i * t, y - 2.4f * u, x + (i + 1) * t, y + .5f, p);
            }
        }
        shader(new LinearGradient(x, 0, x + width, 0,
            new int[] {0x1affffff, 0, 0x33000000}, null, Shader.TileMode.CLAMP));
        c.drawRect(x, y + height - standing * course, x + width, y + height, p);
        p.setShader(null);
    }

    private void gate(float x, float bottom, int stone, float share, boolean outline) {
        if (outline) {
            dashes(stone);
            arch(x, bottom, 8 * u, 9 * u);
            c.drawPath(path, p);
            solid();
            return;
        }
        c.save();
        c.clipRect(0, bottom - 19 * u * share, w, h);
        block(x - 10 * u, bottom - 19 * u, 20 * u, 19 * u, stone, 1.05f, 1, false, true);
        fill(shade(stone, .72f));
        arch(x, bottom, 7.2f * u, 8 * u);
        c.drawPath(path, p);
        fill(0xff4a2f20);
        arch(x, bottom, 6 * u, 7.4f * u);
        c.drawPath(path, p);
        fill(0x55000000);
        for (int i = -2; i <= 2; i++) c.drawRect(x + i * 2.3f * u - .2f * u, bottom - 15 * u, x + i * 2.3f * u + .2f * u, bottom, p);
        fill(0xffd9a441);
        c.drawCircle(x - 1.4f * u, bottom - 5.5f * u, .7f * u, p);
        c.drawCircle(x + 1.4f * u, bottom - 5.5f * u, .7f * u, p);
        c.restore();
    }

    private void arch(float x, float bottom, float half, float straight) {
        path.rewind();
        path.moveTo(x - half, bottom);
        path.lineTo(x - half, bottom - straight);
        path.quadTo(x - half, bottom - straight - half * .8f, x, bottom - straight - half * 1.25f);
        path.quadTo(x + half, bottom - straight - half * .8f, x + half, bottom - straight);
        path.lineTo(x + half, bottom);
        path.close();
    }

    private void window(float x, float y) {
        fill(0xffffcf73);
        arch(x, y + 4.5f * u, 1.3f * u, 2.6f * u);
        c.drawPath(path, p);
    }

    private void dome(float x, float base, float r, int color, float share, boolean outline) {
        path.rewind();
        path.moveTo(x - r, base);
        path.cubicTo(x - r * 1.25f, base - r * .7f, x - r * .45f, base - r * 1.05f, x, base - r * 1.5f);
        path.cubicTo(x + r * .45f, base - r * 1.05f, x + r * 1.25f, base - r * .7f, x + r, base);
        path.close();
        if (outline) {
            dashes(color);
            c.drawPath(path, p);
            solid();
            return;
        }
        c.save();
        c.clipRect(0, base - r * 2.6f * share, w, base + 1);
        shader(new LinearGradient(x - r, 0, x + r, 0, shade(color, 1.25f), shade(color, .7f),
            Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
        fill(0xffe2b552);
        c.drawRect(x - .25f * u, base - r * 2, x + .25f * u, base - r * 1.45f, p);
        crescentShape(x, base - r * 2.15f, 1.7f * u);
        c.restore();
    }

    private void flag(float x, float base) {
        fill(0xff5a4636);
        c.drawRect(x - .3f * u, base - 11 * u, x + .3f * u, base, p);
        path.rewind();
        path.moveTo(x, base - 11 * u);
        path.quadTo(x + 4 * u, base - 12.4f * u, x + 8 * u, base - 10.4f * u);
        path.lineTo(x + 6.6f * u, base - 8.6f * u);
        path.lineTo(x + 8 * u, base - 6.6f * u);
        path.quadTo(x + 4 * u, base - 8.4f * u, x, base - 6.6f * u);
        path.close();
        fill(0xff1f6f78);
        c.drawPath(path, p);
    }

    private void hill(float ground, int color) {
        path.rewind();
        path.moveTo(0, h);
        path.lineTo(0, ground + 7 * u);
        path.quadTo(w * .16f, ground + 1.5f * u, w / 2 - 38 * u, ground + 1.5f * u);
        path.lineTo(w / 2 + 38 * u, ground + 1.5f * u);
        path.quadTo(w * .84f, ground + 1.5f * u, w, ground + 9 * u);
        path.lineTo(w, h);
        path.close();
        fill(color);
        c.drawPath(path, p);
    }

    // ---- reminder views -------------------------------------------------------------------

    /** Full-screen pictures; the upper part stays calm because text is laid over it. */
    void view(Canvas canvas, float width, float height, int kind) {
        begin(canvas, width, height);
        c.save();
        c.translate(0, -LIFT[kind] * h);
        fill(GROUND[kind]);
        c.drawRect(0, h - 1, w, h * (1 + LIFT[kind]), p);
        switch (kind) {
            case 0 -> nightMosque();
            case 1 -> desertDusk();
            case 2 -> dawnMountains();
            case 3 -> seaMosque();
            case 4 -> haram();
            default -> greenDome();
        }
        c.restore();
        // Keeps white text readable on every sky.
        shader(new LinearGradient(0, 0, 0, h, new int[] {0x73000814, 0x59000814, 0},
            new float[] {0, .5f, .72f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private void nightMosque() {
        sky(new int[] {0xff07142b, 0xff17345c, 0xffd9965b}, h);
        stars(4, h * .6f, 110);
        crescent(w * .87f, h * (LIFT[0] + .065f), 5 * u);
        float g = h;
        int far = 0xff1a3054;
        int near = 0xff0a1628;
        minaret(w * .3f, g, 52 * u, 2 * u, far);
        minaret(w * .7f, g, 52 * u, 2 * u, far);
        minaret(w * .16f, g, 74 * u, 3 * u, near);
        minaret(w * .84f, g, 74 * u, 3 * u, near);
        mosqueBody(w / 2, g, near);
        lights(w / 2, g);
    }

    private void desertDusk() {
        sky(new int[] {0xff2b1f55, 0xffa8446a, 0xfffcb65c}, h * .8f);
        stars(9, h * .3f, 40);
        glow(w * .66f, h * .69f, 12 * u, 0xffffe9b0);
        ridge(h * .72f, 7 * u, 5, 0xffb5605c);
        minaret(w * .26f, h * .8f, 34 * u, 1.6f * u, 0xff6e3350);
        int color = 0xff6e3350;
        fill(color);
        c.drawRect(w * .26f, h * .755f, w * .26f + 24 * u, h * .8f, p);
        domeShape(w * .26f + 12 * u, h * .756f, 7 * u, color);
        dune(h * .775f, .3f, 0xffc56a45);
        dune(h * .84f, .72f, 0xff9a4636);
        palm(w * .87f, h * .87f, 25 * u, 0xff3d1a2c);
        palm(w * .77f, h * .885f, 17 * u, 0xff3d1a2c);
        dune(h * .91f, .4f, 0xff5a2430);
    }

    private void dawnMountains() {
        sky(new int[] {0xff14285a, 0xff7a78ad, 0xffffc79a}, h * .8f);
        stars(21, h * .25f, 30);
        glow(w * .5f, h * .72f, 10 * u, 0xfffff0c8);
        peaks(h * .74f, 22 * u, 2, 0xff8c84b0);
        peaks(h * .81f, 20 * u, 8, 0xff5a5a8c);
        peaks(h * .89f, 15 * u, 5, 0xff34386a);
        minaret(w * .72f, h * .93f, 34 * u, 1.7f * u, 0xff141a3c);
        domeShape(w * .72f - 11 * u, h * .905f, 6 * u, 0xff141a3c);
        fill(0xff141a3c);
        c.drawRect(w * .72f - 18 * u, h * .904f, w * .72f, h * .94f, p);
        ridge(h * .945f, 5 * u, 13, 0xff141a3c);
        birds(w * .3f, h * .6f, 0xff2a2f60);
    }

    private void seaMosque() {
        float sea = h * .78f;
        sky(new int[] {0xff0d3049, 0xff1f7a86, 0xffffd9a0}, sea);
        glow(w * .5f, sea - 3 * u, 14 * u, 0xfffff2cc);
        shader(new LinearGradient(0, sea, 0, h, 0xffe0b98c, 0xff0b3b4c, Shader.TileMode.CLAMP));
        c.drawRect(0, sea, w, h, p);
        p.setShader(null);
        int color = 0xff123f4d;
        c.save();
        c.clipRect(0, 0, w, sea);
        whiteMosque(sea, color);
        c.restore();
        c.save(); // the reflection
        c.clipRect(0, sea, w, h);
        c.scale(1, -.55f, 0, sea);
        whiteMosque(sea, 0x66123f4d);
        c.restore();
        Random r = new Random(3);
        for (int i = 0; i < 46; i++) {
            float y = sea + (h - sea) * r.nextFloat();
            float half = (2 + 7 * r.nextFloat()) * u * (.4f + (y - sea) / (h - sea));
            float x = w * r.nextFloat();
            fill(i % 3 == 0 ? 0x66fff0cf : 0x33ffffff);
            c.drawRoundRect(x - half, y, x + half, y + .45f * u, u, u, p);
        }
    }

    private void whiteMosque(float base, int color) {
        minaret(w * .2f, base, 50 * u, 2 * u, color);
        minaret(w * .8f, base, 50 * u, 2 * u, color);
        fill(color);
        c.drawRect(w * .5f - 26 * u, base - 13 * u, w * .5f + 26 * u, base, p);
        c.drawRect(w * .5f - 13 * u, base - 18 * u, w * .5f + 13 * u, base - 12 * u, p);
        domeShape(w * .5f, base - 17.5f * u, 12 * u, color);
        domeShape(w * .5f - 19 * u, base - 12.5f * u, 5 * u, color);
        domeShape(w * .5f + 19 * u, base - 12.5f * u, 5 * u, color);
    }

    private void haram() {
        sky(new int[] {0xff0a1230, 0xff27386e, 0xffb98a6a}, h * .85f);
        stars(15, h * .5f, 80);
        crescent(w * .13f, h * (LIFT[4] + .065f), 5 * u);
        float g = h * .9f;
        int wall = 0xff8f7f78;
        for (float x : new float[] {.08f, .24f, .76f, .92f}) minaret(w * x, g, 60 * u, 2.2f * u, 0xff6d6470);
        fill(0xff5d5563);
        c.drawRect(0, g - 17 * u, w, g, p);
        for (float x = 3 * u; x < w; x += 6 * u) {
            fill(0xffffcf80);
            arch(x, g - 2 * u, 1.9f * u, 4.5f * u);
            c.drawPath(path, p);
            fill(0xffe9b968);
            arch(x, g - 10 * u, 1.5f * u, 2.6f * u);
            c.drawPath(path, p);
        }
        shader(new LinearGradient(0, g, 0, h, 0xffe9dccb, wall, Shader.TileMode.CLAMP));
        c.drawRect(0, g, w, h, p);
        p.setShader(null);
        float half = 15 * u;
        float top = g - 27 * u;
        float bottom = g + 5 * u;
        fill(0x44000000);
        c.drawOval(w / 2 - 21 * u, bottom - 2 * u, w / 2 + 25 * u, bottom + 3 * u, p);
        path.rewind(); // the far side of the Kaaba
        path.moveTo(w / 2 + half * .45f, top);
        path.lineTo(w / 2 + half * 1.15f, top + 2.4f * u);
        path.lineTo(w / 2 + half * 1.15f, bottom - 3 * u);
        path.lineTo(w / 2 + half * .45f, bottom);
        path.close();
        fill(0xff0c0c10);
        c.drawPath(path, p);
        fill(0xff18181e);
        c.drawRect(w / 2 - half, top, w / 2 + half * .45f, bottom, p);
        fill(0xffd8ab4e);
        c.drawRect(w / 2 - half, top + 7 * u, w / 2 + half * .45f, top + 9.6f * u, p);
        path.rewind();
        path.moveTo(w / 2 + half * .45f, top + 7 * u);
        path.lineTo(w / 2 + half * 1.15f, top + 8.6f * u);
        path.lineTo(w / 2 + half * 1.15f, top + 10.8f * u);
        path.lineTo(w / 2 + half * .45f, top + 9.6f * u);
        path.close();
        fill(0xffa9812f);
        c.drawPath(path, p);
        fill(0xffd8ab4e);
        c.drawRect(w / 2 - 1 * u, bottom - 15 * u, w / 2 + 4 * u, bottom - 4.5f * u, p);
    }

    private void greenDome() {
        sky(new int[] {0xff20386e, 0xffc07a7e, 0xffffd199}, h * .9f);
        glow(w * .22f, h * .68f, 9 * u, 0xfffff0c0);
        float g = h * .97f;
        int stone = 0xffd9c3a5;
        minaret(w * .12f, g, 66 * u, 2.6f * u, shade(stone, .8f));
        minaret(w * .8f, g, 78 * u, 3 * u, stone);
        fill(shade(stone, .82f));
        c.drawRect(0, g - 22 * u, w, h, p);
        for (float x = 5 * u; x < w; x += 9 * u) {
            fill(0xff7a5c4a);
            arch(x, g - 4 * u, 2.8f * u, 8 * u);
            c.drawPath(path, p);
        }
        fill(shade(stone, .92f));
        c.drawRect(w * .5f - 13 * u, g - 32 * u, w * .5f + 13 * u, g - 21 * u, p);
        shader(new LinearGradient(w * .5f - 12 * u, 0, w * .5f + 12 * u, 0,
            0xff3f9d6c, 0xff1c5c40, Shader.TileMode.CLAMP));
        path.rewind();
        path.addArc(w * .5f - 12 * u, g - 48 * u, w * .5f + 12 * u, g - 16 * u, 180, 180);
        path.close();
        c.drawPath(path, p);
        p.setShader(null);
        fill(0xffe2b552);
        c.drawRect(w * .5f - .3f * u, g - 54 * u, w * .5f + .3f * u, g - 47.5f * u, p);
        crescentShape(w * .5f, g - 55.5f * u, 1.9f * u);
        fill(shade(stone, .6f));
        c.drawRect(0, g - 1.5f * u, w, h, p);
        birds(w * .55f, h * .63f, 0xff4a3a5a);
    }

    // ---- pieces ---------------------------------------------------------------------------

    private void sky(int[] colors, float horizon) {
        shader(new LinearGradient(0, 0, 0, horizon, colors, new float[] {0, .6f, 1},
            Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private void stars(int seed, float until, int count) {
        Random r = new Random(seed);
        for (int i = 0; i < count; i++) {
            float x = r.nextFloat() * w;
            float y = r.nextFloat() * until;
            fill(Color.argb((int) ((1 - y / until) * 170) + 60, 255, 250, 235));
            c.drawCircle(x, y, (.15f + .3f * r.nextFloat() * r.nextFloat()) * u, p);
        }
    }

    private void glow(float x, float y, float r, int color) {
        shader(new RadialGradient(x, y, r * 4.5f, (color & 0xffffff) | 0x99000000,
            color & 0xffffff, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        fill(color);
        c.drawCircle(x, y, r, p);
    }

    private void crescent(float x, float y, float r) {
        shader(new RadialGradient(x, y, r * 4, 0x40fff1cc, 0x00fff1cc, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 4, p);
        p.setShader(null);
        fill(0xfffbeac2);
        crescentShape(x, y, r);
    }

    private void crescentShape(float x, float y, float r) {
        path.rewind();
        path.addCircle(x, y, r, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(x + r * .42f, y - r * .22f, r * .84f, Path.Direction.CW);
        path.op(cut, Path.Op.DIFFERENCE);
        c.drawPath(path, p);
    }

    private void minaret(float x, float base, float height, float half, int color) {
        fill(color);
        float top = base - height;
        c.drawRect(x - half, top + height * .3f, x + half, base, p);
        c.drawRect(x - half * 1.55f, top + height * .3f, x + half * 1.55f, top + height * .3f + half * .8f, p);
        c.drawRect(x - half * .72f, top + height * .14f, x + half * .72f, top + height * .3f, p);
        c.drawRect(x - half * 1.15f, top + height * .14f, x + half * 1.15f, top + height * .14f + half * .6f, p);
        path.rewind();
        path.moveTo(x - half * .8f, top + height * .145f);
        path.quadTo(x - half * .7f, top + height * .08f, x, top);
        path.quadTo(x + half * .7f, top + height * .08f, x + half * .8f, top + height * .145f);
        path.close();
        c.drawPath(path, p);
    }

    private void domeShape(float x, float base, float r, int color) {
        fill(color);
        path.rewind();
        path.moveTo(x - r, base);
        path.cubicTo(x - r * 1.22f, base - r * .75f, x - r * .4f, base - r * 1.05f, x, base - r * 1.5f);
        path.cubicTo(x + r * .4f, base - r * 1.05f, x + r * 1.22f, base - r * .75f, x + r, base);
        path.close();
        c.drawPath(path, p);
        c.drawRect(x - .2f * u, base - r * 1.45f - 3 * u, x + .2f * u, base - r * 1.4f, p);
    }

    private void mosqueBody(float x, float base, int color) {
        fill(color);
        c.drawRect(x - 40 * u, base - 17 * u, x + 40 * u, base, p);
        c.drawRect(x - 27 * u, base - 23 * u, x + 27 * u, base - 16 * u, p);
        domeShape(x, base - 22.5f * u, 14 * u, color);
        domeShape(x - 21 * u, base - 22.5f * u, 6 * u, color);
        domeShape(x + 21 * u, base - 22.5f * u, 6 * u, color);
    }

    private void lights(float x, float base) {
        fill(0xfff2b75e);
        for (int i = -3; i <= 3; i++) {
            arch(x + i * 9.5f * u, base, i == 0 ? 3.6f * u : 2.2f * u, i == 0 ? 9 * u : 6.5f * u);
            c.drawPath(path, p);
        }
    }

    private void ridge(float y, float height, int seed, int color) {
        Random r = new Random(seed);
        float a = r.nextFloat() * 6;
        path.rewind();
        path.moveTo(0, h);
        for (int i = 0; i <= 60; i++) {
            float t = i / 60f;
            path.lineTo(t * w, (float) (y - height * (.5 + .3 * Math.sin(a + t * 5) + .2 * Math.sin(a * 2 + t * 11))));
        }
        path.lineTo(w, h);
        path.close();
        fill(color);
        c.drawPath(path, p);
    }

    private void peaks(float y, float height, int seed, int color) {
        Random r = new Random(seed);
        path.rewind();
        path.moveTo(0, h);
        path.lineTo(0, y - height * .4f);
        int n = 7;
        for (int i = 0; i < n; i++) {
            float x = (i + .25f + .5f * r.nextFloat()) * w / n;
            path.lineTo(x, y - height * (i % 2 == 0 ? .55f + .45f * r.nextFloat() : .1f + .25f * r.nextFloat()));
        }
        path.lineTo(w, y - height * .5f);
        path.lineTo(w, h);
        path.close();
        shader(new LinearGradient(0, y - height, 0, y + height, shade(color, 1.12f), shade(color, .85f), Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
    }

    private void dune(float y, float crest, int color) {
        path.rewind();
        path.moveTo(0, h);
        path.lineTo(0, y + 4 * u);
        path.cubicTo(w * crest * .5f, y + 2 * u, w * crest * .8f, y - 6 * u, w * crest, y - 6 * u);
        path.cubicTo(w * (crest + .12f), y - 5 * u, w * (crest + .2f), y + 5 * u, w, y + 1 * u);
        path.lineTo(w, h);
        path.close();
        shader(new LinearGradient(0, y - 6 * u, w, y + 14 * u, shade(color, 1.18f), shade(color, .8f), Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
    }

    private void palm(float x, float base, float height, int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(height * .05f);
        path.rewind();
        path.moveTo(x, base);
        path.quadTo(x + height * .1f, base - height * .5f, x - height * .02f, base - height);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        float tx = x - height * .02f;
        float ty = base - height;
        for (float a : new float[] {-160, -125, -90, -55, -20, 10, -190}) {
            double r = Math.toRadians(a);
            float l = height * .42f;
            float ex = (float) (tx + Math.cos(r) * l);
            float ey = (float) (ty + Math.sin(r) * l * .55f + height * .1f);
            float mx = (float) (tx + Math.cos(r) * l * .55f);
            float my = (float) (ty + Math.sin(r) * l * .75f - height * .06f);
            path.rewind();
            path.moveTo(tx, ty);
            path.quadTo(mx, my, ex, ey);
            path.quadTo(mx, my + height * .1f, tx, ty + height * .03f);
            path.close();
            c.drawPath(path, p);
        }
    }

    private void birds(float x, float y, int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(.4f * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        float[][] at = {{0, 0, 1}, {7, -3, .8f}, {13, 1, .7f}, {5, 5, .6f}};
        for (float[] b : at) {
            float s = 2.4f * u * b[2];
            float bx = x + b[0] * u;
            float by = y + b[1] * u;
            path.rewind();
            path.moveTo(bx - s, by - s * .4f);
            path.quadTo(bx - s * .4f, by - s * .6f, bx, by);
            path.quadTo(bx + s * .4f, by - s * .6f, bx + s, by - s * .4f);
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** A translucent colour left in the paint would also fade the shader. */
    private void shader(Shader shader) {
        p.setColor(Color.BLACK);
        p.setShader(shader);
    }

    private void dashes(int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(.45f * u);
        p.setPathEffect(new DashPathEffect(new float[] {1.6f * u, 1.3f * u}, 0));
    }

    private void solid() {
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
    }

    private void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private static int shade(int color, float by) {
        return Color.argb(Color.alpha(color), clamp(Color.red(color) * by),
            clamp(Color.green(color) * by), clamp(Color.blue(color) * by));
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(clamp(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            clamp(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            clamp(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    static int hourNow() {
        return Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
    }
}
