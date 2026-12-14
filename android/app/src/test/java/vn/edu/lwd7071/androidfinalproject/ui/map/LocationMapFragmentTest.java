package vn.edu.lwd7071.androidfinalproject.ui.map;

import static org.junit.Assert.assertEquals;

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
}
