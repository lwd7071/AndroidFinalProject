package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class AppearanceSelectionTest {
    @Test public void validatesPhotoRequirementAndResolvesAssetId() {
        assertFalse(AppearanceSelection.canApply("PHOTO", false, null));
        assertTrue(AppearanceSelection.canApply("PHOTO", true, null));
        assertTrue(AppearanceSelection.canApply("PHOTO", false, "asset-old"));
        assertTrue(AppearanceSelection.canApply("PATTERN", false, null));

        assertEquals("asset-old", AppearanceSelection.resolvedAsset("PHOTO", "asset-old"));
        assertEquals(null, AppearanceSelection.resolvedAsset("SOLID", "asset-old"));
    }

    @Test public void producesStableSignatureOnlyWhenSelectionMatches() {
        String a = AppearanceSelection.signature("OCEAN", "PATTERN", "ADMINS", "op-1");
        String b = AppearanceSelection.signature("OCEAN", "PATTERN", "ADMINS", "op-1");
        String c = AppearanceSelection.signature("PLUM", "PATTERN", "ADMINS", "op-1");
        assertEquals(a, b);
        assertNotEquals(a, c);
    }
}
