package vn.edu.lwd7071.androidfinalproject.core;

import static org.junit.Assert.assertThrows;
import java.io.IOException;
import org.junit.Test;

public class AudioRecorderValidationTest {
    @Test public void rejectsRecordingsShorterThanOneSecond() {
        assertThrows(IOException.class, () -> AudioRecorder.requireDuration(999));
    }

    @Test public void acceptsExactlyOneSecond() throws IOException {
        AudioRecorder.requireDuration(1000);
    }
}
