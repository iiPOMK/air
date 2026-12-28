package com.hisn.app;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.ContextThemeWrapper;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Renders every picture and screen to build/previews, to be looked at. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PreviewTest {
    static void save(Bitmap b, String name) throws Exception {
        File f = new File("build/previews/" + name + ".png");
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) {
            assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, o));
        }
    }

    @Test
    public void scenes() throws Exception {
        Bitmap sheet = Bitmap.createBitmap(6 * 360, 800 + 420, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        Scene s = new Scene();
        int[] hours = {5, 12, 18, 22, 12, 18};
        for (int i = 0; i < 6; i++) {
            c.save();
            c.translate(i * 360, 0);
            c.clipRect(0, 0, 360, 800);
            s.view(c, 360, 800, i);
            c.restore();
            c.save();
            c.translate(i * 360, 800);
            c.clipRect(0, 0, 360, 420);
            s.fortress(c, 360, 420, hours[i], i, .5f);
            c.restore();
        }
        save(sheet, "scenes");
    }

    private static Bitmap draw(View v, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    private static void row(String name, Bitmap... all) throws Exception {
        int w = 0;
        int h = 0;
        for (Bitmap b : all) {
            w += b.getWidth() + 24;
            h = Math.max(h, b.getHeight());
        }
        Bitmap sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        c.drawColor(0xff777777);
        int x = 0;
        for (Bitmap b : all) {
            c.drawBitmap(b, x, 0, null);
            x += b.getWidth() + 24;
        }
        save(sheet, name);
    }

    private static Bitmap main(boolean protection, int height) {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        if (protection) a.findViewById(R.id.tab_protection).performClick();
        return draw(a.findViewById(android.R.id.content), 720, height);
    }

    private static void screens(String name) throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Store store = new Store(app);
        HisnVpnService.running = false;
        Bitmap welcome = main(false, 1600);
        store.setWelcomed();
        Bitmap off = main(false, 1600);
        store.setReason("أريد أن أرضي ربي وأحفظ بيتي");
        store.setEnabled(true);
        HisnVpnService.running = true;
        app.getSharedPreferences("hisn", 0).edit().putInt("resisted", 14).putLong("blocked", 23)
            .putLong("streak_start", System.currentTimeMillis() - 17 * 86_400_000L - 5000).commit();
        store.setCustom(Set.of("x.com", "reddit.com"));
        Bitmap partial = main(false, 2300);
        Bitmap steps = main(true, 2300);
        row(name, welcome, off, partial, steps);
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h800dp-xhdpi")
    public void light() throws Exception {
        screens("light");
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h800dp-night-xhdpi")
    public void dark() throws Exception {
        screens("dark");
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h800dp-xhdpi")
    public void covers() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Context themed = new ContextThemeWrapper(app, R.style.AppTheme);
        Store store = new Store(app);
        store.setReason("أريد أن أرضي ربي وأحفظ بيتي");
        Bitmap[] all = new Bitmap[6];
        Cover.Kind[] kinds = {Cover.Kind.SITE, Cover.Kind.SITE, Cover.Kind.PICTURE,
            Cover.Kind.SITE, Cover.Kind.FEED, Cover.Kind.REPAIR};
        for (int i = 0; i < all.length; i++) {
            boolean picture = kinds[i] == Cover.Kind.PICTURE || kinds[i] == Cover.Kind.FEED;
            Cover c = new Cover(themed, store, kinds[i], () -> {}, picture ? () -> {} : null);
            for (int t = 0; i > 0 && t < 30; t++) c.tick();
            all[i] = draw(c.view, 720, 1600);
        }
        row("covers", all);
    }

    @Test
    @Config(qualifiers = "ar-w360dp-h800dp-xhdpi")
    public void sheets() throws Exception {
        new Store(RuntimeEnvironment.getApplication()).setWelcomed();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Sheet pledge = a.pledgeSheet(0, a.getResources().getStringArray(R.array.pledge));
        pledge.input.setText("أنا أعلم");
        pledge.error(R.string.pledge_wrong);
        Sheet lock = new Sheet(a, a.getString(R.string.lock), a.getString(R.string.lock_text, "3 أيام"))
            .primary(a.getString(R.string.lock_confirm), null);
        Sheet guard = new Sheet(a, a.getString(R.string.step_guard), a.getString(R.string.guard_text)
            + "\n\n" + a.getString(R.string.guard_restricted))
            .primary(a.getString(R.string.guard_open), null);
        row("sheets", draw(pledge.view, 720, 1600), draw(a.delaySheet().view, 720, 1600),
            draw(lock.view, 720, 1600), draw(guard.view, 720, 1600));
    }
}
