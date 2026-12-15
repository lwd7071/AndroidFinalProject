package vn.edu.lwd7071.androidfinalproject.ui.media;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import vn.edu.lwd7071.androidfinalproject.ui.media.ImageViewerFragment.SourceType;

public final class ImageViewerFragmentTest {
    @Test public void resolvesDrawableSourceFirst() {
        assertEquals(SourceType.DRAWABLE,
                ImageViewerFragment.resolveSource(42, "/tmp/a.jpg", "c1", "m1"));
    }

    @Test public void resolvesRemoteAndContentUris() {
        assertEquals(SourceType.URI,
                ImageViewerFragment.resolveSource(0, "https://example.com/photo.jpg", null, null));
        assertEquals(SourceType.URI,
                ImageViewerFragment.resolveSource(0, "content://media/external/images/1", null, null));
    }

    @Test public void resolvesLocalFileAndRepositoryFallback() {
        assertEquals(SourceType.LOCAL_FILE,
                ImageViewerFragment.resolveSource(0, "/data/user/0/photo.jpg", null, null));
        assertEquals(SourceType.REPOSITORY,
                ImageViewerFragment.resolveSource(0, "", "conv-1", "client-1"));
    }

    @Test public void returnsInvalidWhenNoSourceProvided() {
        assertEquals(SourceType.INVALID,
                ImageViewerFragment.resolveSource(0, "   ", "", null));
    }
}
