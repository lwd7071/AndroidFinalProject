package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.allOf;

import android.content.ClipboardManager;
import android.os.SystemClock;
import androidx.test.espresso.AmbiguousViewMatcherException;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

@RunWith(AndroidJUnit4.class)
public final class InboxToChatEspressoTest {
    @Test public void demoInboxOpensRoomSendsTextAndRetriesFailedBubble() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Mai")).check(matches(isDisplayed())));
            onView(withText("Mai")).perform(click());
            eventually(() -> onView(withText("Tin nhắn này cần gửi lại.")).check(matches(isDisplayed())));
            onView(withText(R.string.chat_failed_retry)).perform(click());
            onView(withId(R.id.chat_input)).perform(replaceText("  Test chat  "));
            onView(withId(R.id.chat_send)).perform(click());
            eventually(() -> onView(allOf(withId(R.id.chat_bubble), withText("Test chat"))).check(matches(isDisplayed())));
            onView(withId(R.id.chat_input)).check(matches(withText("")));
        }
    }

    @Test public void demoGroupShowsImageFileAndUnavailablePreview() throws Exception {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Đội Android")).perform(click()));
            eventually(() -> onView(withText(R.string.chat_demo_photo)).check(matches(isDisplayed())));
            TabletChatTest.capture(androidx.test.core.app.ApplicationProvider.getApplicationContext(),
                    "phase3-demo-chat-attachments");
            openAttachment(R.string.chat_demo_photo);
            onView(withId(R.id.demo_attachment_image)).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withId(R.id.demo_attachment_image)).check(matches(isDisplayed()));
            pressBack();
            openAttachment(R.string.chat_demo_file);
            onView(withText(R.string.chat_demo_file_body)).check(matches(isDisplayed()));
            TabletChatTest.capture(androidx.test.core.app.ApplicationProvider.getApplicationContext(),
                    "phase3-demo-file-preview");
            pressBack();
            openAttachment(R.string.chat_demo_missing_photo);
            onView(allOf(withId(android.R.id.message), withText(R.string.chat_attachment_unavailable)))
                    .check(matches(isDisplayed()));
        }
    }

    @Test public void longPressOffersShareAndCopiesTheSelectedMessage() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        String text = "Tin nhắn này cần gửi lại.";
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Mai")).perform(click()));
            eventually(() -> onView(allOf(withId(R.id.chat_bubble), withText(text))).perform(longClick()));
            onView(withText(R.string.chat_share)).check(matches(isDisplayed()));
            onView(withText(R.string.chat_copy)).perform(click());
            scenario.onActivity(activity -> {
                var clipboard = activity.getSystemService(ClipboardManager.class);
                org.junit.Assert.assertEquals(text, clipboard.getPrimaryClip().getItemAt(0).getText().toString());
                if (android.os.Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip();
            });
        }
    }

    private static void openAttachment(int title) {
        eventually(() -> onView(allOf(withId(R.id.chat_attachment), hasDescendant(withText(title))))
                .perform(click()));
    }

    private static void eventually(Runnable check) {
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (true) {
            try { check.run(); return; }
            catch (AssertionError | androidx.test.espresso.NoMatchingViewException | AmbiguousViewMatcherException pending) {
                if (SystemClock.elapsedRealtime() >= deadline) throw pending;
                SystemClock.sleep(40);
            }
        }
    }
}
