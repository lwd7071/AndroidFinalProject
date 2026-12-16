package vn.edu.lwd7071.androidfinalproject.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class AvatarImageTest {
    @Test public void acceptsOnlyHttpsCloudinaryUrlsByDefault() {
        assertTrue(AvatarImage.isAllowedUrl(
                "https://res.cloudinary.com/demo/image/upload/v1/profile_avatars/abc.jpg", false));
        assertFalse(AvatarImage.isAllowedUrl(null, false));
        assertFalse(AvatarImage.isAllowedUrl("", false));
        assertFalse(AvatarImage.isAllowedUrl("http://res.cloudinary.com/demo/a.jpg", false));
        assertFalse(AvatarImage.isAllowedUrl("https://evil.example.com/a.jpg", false));
        assertFalse(AvatarImage.isAllowedUrl("http://10.0.2.2:8089/fixture/profile_avatars/a.jpg", false));
    }

    @Test public void acceptsLocalFixtureAvatarOnlyWhenFlagEnabled() {
        assertTrue(AvatarImage.isAllowedUrl(
                "http://10.0.2.2:8089/fixture/profile_avatars/u1.jpg", true));
        assertFalse(AvatarImage.isAllowedUrl(
                "http://10.0.2.2:8089/other/u1.jpg", true));
    }
}
