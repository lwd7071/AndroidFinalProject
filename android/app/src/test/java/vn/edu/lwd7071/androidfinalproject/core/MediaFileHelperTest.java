package vn.edu.lwd7071.androidfinalproject.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.junit.Test;

public class MediaFileHelperTest {
    @Test public void copiesExactlyTheByteLimit() throws IOException {
        byte[] content = {1, 2, 3};
        var result = new ByteArrayOutputStream();
        assertEquals(3, MediaFileHelper.copyBounded(new ByteArrayInputStream(content), result, 3));
        assertArrayEquals(content, result.toByteArray());
    }

    @Test public void rejectsEmptyAndOversizeStreams() {
        var result = new ByteArrayOutputStream();
        assertThrows(IOException.class,
                () -> MediaFileHelper.copyBounded(new ByteArrayInputStream(new byte[0]), result, 3));
        assertThrows(IOException.class,
                () -> MediaFileHelper.copyBounded(new ByteArrayInputStream(new byte[4]), result, 3));
    }

    @Test public void propagatesInterruptedRead() {
        var source = new java.io.InputStream() {
            @Override public int read() throws IOException {
                throw new IOException("URI revoked");
            }
        };
        assertThrows(IOException.class, () -> MediaFileHelper.copyBounded(source, new ByteArrayOutputStream(), 3));
    }
}
