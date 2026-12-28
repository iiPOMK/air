package com.hisn.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.Dialog;
import android.os.Looper;
import android.widget.EditText;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/** Nobody may be locked in: after the wait the pledge must really turn everything off. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WayOutTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private final Store store = new Store(app);

    private MainActivity lockedApp() {
        store.setWelcomed();
        store.setEnabled(true);
        store.lock();
        HisnVpnService.running = true;
        return Robolectric.buildActivity(MainActivity.class).setup().get();
    }

    private static void tap(Dialog d, int id) {
        d.findViewById(id).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void askingStartsTheWait() {
        MainActivity a = lockedApp();
        a.findViewById(R.id.request_off).performClick();
        tap(ShadowDialog.getLatestDialog(), R.id.sheet_secondary);
        assertEquals(OffTimer.State.WAITING, store.offTimer().state);
        assertTrue(store.locked());
        a.findViewById(R.id.primary).performClick(); // keep the protection
        assertEquals(OffTimer.State.NONE, store.offTimer().state);
    }

    @Test
    public void pledgeTurnsEverythingOff() {
        MainActivity a = lockedApp();
        store.requestOff();
        app.getSharedPreferences("hisn", 0).edit().putLong("off_remaining", -1).commit();
        assertEquals(OffTimer.State.READY, store.offTimer().state);
        a.findViewById(R.id.turn_off).performClick();
        for (String sentence : a.getResources().getStringArray(R.array.pledge)) {
            Dialog d = ShadowDialog.getLatestDialog();
            EditText input = d.findViewById(R.id.sheet_input);
            input.append(sentence); // refused: longer than a keyboard adds at once
            assertEquals("", input.getText().toString());
            tap(d, R.id.sheet_primary);
            assertTrue(d.isShowing());
            for (char c : sentence.toCharArray()) input.append(String.valueOf(c));
            assertTrue(store.enabled());
            tap(d, R.id.sheet_primary);
            assertFalse(d.isShowing());
        }
        assertFalse(store.enabled());
        assertFalse(store.locked());
    }
}
