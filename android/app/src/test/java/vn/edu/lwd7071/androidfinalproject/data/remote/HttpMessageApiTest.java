package vn.edu.lwd7071.androidfinalproject.data.remote;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class HttpMessageApiTest {
    @Test public void onlyExplicitFixtureModeAllowsTheExactEmulatorHostAndPort() {
        assertTrue(new HttpMessageApi("https://chat.example.test").configured());
        assertFalse(new HttpMessageApi("http://10.0.2.2:8089").configured());
        assertTrue(new HttpMessageApi("http://10.0.2.2:8089", true).configured());
        assertFalse(new HttpMessageApi("http://chat.example.test:8089", true).configured());
        assertFalse(new HttpMessageApi("http://10.0.2.2:8088", true).configured());
    }
}
