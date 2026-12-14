package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class PresenceFormatterTest {
    @Test public void classifiesOnlineAndRelativeLastSeenBuckets() {
        long now = 1_700_000_000_000L;
        assertEquals(new PresenceFormatter.Display(PresenceFormatter.Kind.ONLINE, 0),
                PresenceFormatter.classify(true, now - 600_000L, now));
        assertEquals(new PresenceFormatter.Display(PresenceFormatter.Kind.JUST_NOW, 0),
                PresenceFormatter.classify(false, now - 30_000L, now));
        assertEquals(new PresenceFormatter.Display(PresenceFormatter.Kind.MINUTES, 5),
                PresenceFormatter.classify(false, now - 5 * 60_000L, now));
        assertEquals(new PresenceFormatter.Display(PresenceFormatter.Kind.HOURS, 3),
                PresenceFormatter.classify(false, now - 3 * 3_600_000L, now));
        assertEquals(new PresenceFormatter.Display(PresenceFormatter.Kind.DAYS, 2),
                PresenceFormatter.classify(false, now - 2 * 86_400_000L, now));
        assertEquals(new PresenceFormatter.Display(PresenceFormatter.Kind.UNKNOWN, 0),
                PresenceFormatter.classify(false, null, now));
    }
}
