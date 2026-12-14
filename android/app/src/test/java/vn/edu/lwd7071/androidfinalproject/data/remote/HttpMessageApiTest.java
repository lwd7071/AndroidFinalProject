package vn.edu.lwd7071.androidfinalproject.data.remote;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class HttpMessageApiTest {
    @Test public void onlyExplicitFixtureModeAllowsTheExactEmulatorHostAndPort() {
        assertTrue(new HttpMessageApi("https://chat.example.test").configured());
        assertFalse(new HttpMessageApi("http://10.0.2.2:8089").configured());
        assertTrue(new HttpMessageApi("http://10.0.2.2:8089", true).configured());
        assertFalse(new HttpMessageApi("http://chat.example.test:8089", true).configured());
        assertFalse(new HttpMessageApi("http://10.0.2.2:8088", true).configured());
    }

    @Test public void validateReceiptAcceptsIntegerTimestampsAndBooleanCreated() throws Exception {
        assertEquals(1760000000123L, HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", 1760000000123L, Boolean.TRUE));
        assertEquals(0L, HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", 0, Boolean.FALSE));
    }

    @Test public void validateReceiptRejectsFractionalMissingOrMismatchedFields() {
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", 1760000000123.45d, Boolean.TRUE));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", -1L, Boolean.TRUE));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", null, Boolean.TRUE));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", 1000L, null));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", 1000L, "true"));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "room-1", 1000L, 1));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "other", "room-1", 1000L, Boolean.TRUE));
        assertThrows(IOException.class, () -> HttpMessageApi.validateReceipt(
                "cid-1", "room-1", "cid-1", "other", 1000L, Boolean.TRUE));
    }
}
