package com.hisn.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class ImageJudgeTest {
    @Test
    public void squaresCoverTheScreen() {
        List<int[]> large = ImageJudge.squares(1080, 2400, 1080);
        assertEquals(3, large.size());
        assertArrayEquals(new int[] {0, 0}, large.get(0));
        assertArrayEquals(new int[] {0, 1320}, large.get(2));
        assertEquals(10, ImageJudge.squares(1080, 2400, 540).size());
        assertEquals(3, ImageJudge.squares(2400, 1080, 1080).size());
    }

    @Test
    public void judgesScores() {
        assertTrue(ImageJudge.crossesLine(new float[] {0, .35f, .05f, .6f, 0}, true));
        assertFalse(ImageJudge.crossesLine(new float[] {0, .35f, .05f, .6f, 0}, false));
        assertFalse(ImageJudge.crossesLine(new float[] {0, .1f, .1f, .75f, .05f}, true));
        assertFalse(ImageJudge.crossesLine(new float[] {0, 0, 0, .05f, .95f}, true)); // swimwear
    }
}
