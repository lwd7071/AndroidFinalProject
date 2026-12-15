package vn.edu.lwd7071.androidfinalproject.ui.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Locale;
import org.junit.Test;

public final class LocationMapFragmentTest {
    @Test public void formatsCoordinatesWithDotDecimalRegardlessOfLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("vi-VN"));
            assertEquals("10.84110, 106.80990", LocationMapFragment.formatCoords(10.8411, 106.8099));
            assertEquals("-33.86882, 151.20929", LocationMapFragment.formatCoords(-33.86882, 151.20929));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test public void rejectsBlankOrPlaceholderMapsApiKeys() {
        assertFalse(LocationMapFragment.hasValidApiKey(null));
        assertFalse(LocationMapFragment.hasValidApiKey(""));
        assertFalse(LocationMapFragment.hasValidApiKey("   "));
        assertFalse(LocationMapFragment.hasValidApiKey("YOUR_API_KEY"));
        assertTrue(LocationMapFragment.hasValidApiKey("AIzaSyExampleKey123456"));
    }

    @Test public void validatesLatitudeAndLongitudeBounds() {
        assertTrue(LocationMapFragment.isValidCoordinates(10.8411, 106.8099));
        assertTrue(LocationMapFragment.isValidCoordinates(-90.0, 180.0));
        assertFalse(LocationMapFragment.isValidCoordinates(91.0, 0.0));
        assertFalse(LocationMapFragment.isValidCoordinates(0.0, -181.0));
        assertFalse(LocationMapFragment.isValidCoordinates(Double.NaN, 106.8));
    }
}
