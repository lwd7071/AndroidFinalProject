package vn.edu.lwd7071.androidfinalproject.data.remote;

import static org.junit.Assert.assertArrayEquals;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class SignedMediaUploadTest {
    private static final byte[] ANDROID_MP4 = {
            0, 0, 0, 24, 'f', 't', 'y', 'p', 'm', 'p', '4', '2', 0, 0, 0, 0,
            'm', 'p', '4', '2', 'i', 's', 'o', 'm', 0, 0, 0, 9, 'm', 'd', 'a', 't', 42
    };

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void androidVoiceUploadUsesM4aBrandAndPreservesSizeAndLocalFile() throws Exception {
        Path file = folder.newFile("voice.m4a").toPath();
        Files.write(file, ANDROID_MP4);
        byte[] expected = ANDROID_MP4.clone();
        System.arraycopy("M4A ".getBytes(StandardCharsets.US_ASCII), 0, expected, 8, 4);

        var upload = new ByteArrayOutputStream();
        SignedMediaUpload.writeUploadFile(file, upload, true);

        assertArrayEquals(expected, upload.toByteArray());
        assertArrayEquals(ANDROID_MP4, Files.readAllBytes(file));
    }

    @Test public void videoKeepsItsMp4Brand() throws Exception {
        Path file = folder.newFile("clip.mp4").toPath();
        Files.write(file, ANDROID_MP4);

        var upload = new ByteArrayOutputStream();
        SignedMediaUpload.writeUploadFile(file, upload, false);

        assertArrayEquals(ANDROID_MP4, upload.toByteArray());
    }
}
