package vn.edu.lwd7071.androidfinalproject.ui.call;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class CallVideoQualityTest {
    @Test public void degradesQuicklyAndWaitsForStableRecovery() {
        var quality = new CallVideoQuality();
        assertEquals(CallVideoQuality.Level.HIGH, quality.update(200_000, .2, .01));
        assertEquals(CallVideoQuality.Level.LOW, quality.update(200_000, .2, .01));
        for (int sample = 0; sample < 4; sample++) {
            assertEquals(CallVideoQuality.Level.LOW, quality.update(900_000, .2, .01));
        }
        assertEquals(CallVideoQuality.Level.HIGH, quality.update(900_000, .2, .01));
    }

    @Test public void sustainedLossFallsBackToAudio() {
        var quality = new CallVideoQuality();
        assertEquals(CallVideoQuality.Level.HIGH, quality.update(900_000, .2, .3));
        assertEquals(CallVideoQuality.Level.AUDIO_ONLY, quality.update(900_000, .2, .3));
    }
}
