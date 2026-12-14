package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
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
            onView(withId(R.id.chat_input)).perform(replaceText("  Test chat  "), closeSoftKeyboard());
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

    @Test public void attachmentSheetShowsSixOptionsAndKeepsDraft() throws Exception {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Mai")).perform(click()));
            eventually(() -> onView(withId(R.id.chat_input)).perform(replaceText("Draft kept")));
            onView(withId(R.id.chat_attach)).perform(click());
            eventually(() -> onView(withId(R.id.attach_option_image)).check(matches(isDisplayed())));
            onView(withId(R.id.attach_option_camera)).check(matches(isDisplayed()));
            onView(withId(R.id.attach_option_audio)).check(matches(isDisplayed()));
            onView(withId(R.id.attach_option_video)).check(matches(isDisplayed()));
            onView(withId(R.id.attach_option_file)).check(matches(isDisplayed()));
            onView(withId(R.id.attach_option_location)).check(matches(isDisplayed()));
            TabletChatTest.capture(androidx.test.core.app.ApplicationProvider.getApplicationContext(),
                    "phase3-attachment-sheet");
            onView(withId(R.id.attach_option_camera)).perform(click());
            onView(withId(R.id.chat_input)).check(matches(withText("Draft kept")));
        }
    }

    @Test public void demoGroupMediaBubblesOfferShareAndCopy() throws Exception {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Đội Android")).perform(click()));
            eventually(() -> onView(withId(R.id.chat_messages)).check(matches(isDisplayed())));
            scenario.onActivity(activity -> {
                androidx.recyclerview.widget.RecyclerView list = activity.findViewById(R.id.chat_messages);
                if (list != null) list.scrollToPosition(0);
            });
            eventually(() -> onView(allOf(withId(R.id.chat_media_title), withText("Khu Công nghệ cao TP.HCM")))
                    .check(matches(isDisplayed())));
            TabletChatTest.capture(androidx.test.core.app.ApplicationProvider.getApplicationContext(),
                    "phase3-media-bubbles");
            onView(allOf(withId(R.id.chat_media_card), hasDescendant(withText("Khu Công nghệ cao TP.HCM"))))
                    .perform(longClick());
            onView(withText(R.string.chat_share)).check(matches(isDisplayed()));
            onView(withText(R.string.chat_copy)).perform(click());
            scenario.onActivity(activity -> {
                var clipboard = activity.getSystemService(ClipboardManager.class);
                String copied = clipboard.getPrimaryClip().getItemAt(0).getText().toString();
                org.junit.Assert.assertTrue(copied.contains("maps.google.com/?q=10.841100,106.809900"));
                if (android.os.Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip();
            });
            // Tap LOCATION bubble -> opens LocationMapFragment with coordinates and external Maps button.
            onView(allOf(withId(R.id.chat_media_card), hasDescendant(withText("Khu Công nghệ cao TP.HCM"))))
                    .perform(click());
            eventually(() -> onView(withId(R.id.location_map_coords)).check(matches(withText("10.84110, 106.80990"))));
            onView(withId(R.id.location_open_external)).check(matches(isDisplayed()));
            pressBack();
            // Tap demo VIDEO bubble (no remote URL) -> opens VideoPlayerFragment showing error + retry.
            eventually(() -> onView(allOf(withId(R.id.chat_media_card), hasDescendant(withText("convo-demo.mp4"))))
                    .perform(click()));
            eventually(() -> onView(withId(R.id.video_player_retry)).check(matches(isDisplayed())));
            pressBack();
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
