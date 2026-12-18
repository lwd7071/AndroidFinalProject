package vn.edu.lwd7071.androidfinalproject.ui.chat;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.not;

import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.AmbiguousViewMatcherException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

/** Espresso verification for Telegram-style inbox folders, reply bar, forward sheet, and group mentions. */
@RunWith(AndroidJUnit4.class)
public final class TelegramFeaturesEspressoTest {
    @Test public void folderChipsFilterInboxByDirectAndGroup() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Mai")).check(matches(isDisplayed())));
            eventually(() -> onView(withText("Đội Android")).check(matches(isDisplayed())));

            onView(withId(R.id.inbox_group)).perform(click());
            eventually(() -> onView(withText("Đội Android")).check(matches(isDisplayed())));
            eventually(() -> onView(withText("Mai")).check(doesNotExist()));

            onView(withId(R.id.inbox_direct)).perform(click());
            eventually(() -> onView(withText("Mai")).check(matches(isDisplayed())));
            eventually(() -> onView(withText("Đội Android")).check(doesNotExist()));

            onView(withId(R.id.inbox_all)).perform(click());
            eventually(() -> onView(withText("Mai")).check(matches(isDisplayed())));
            eventually(() -> onView(withText("Đội Android")).check(matches(isDisplayed())));
        }
    }

    @Test public void replyActionShowsReplyComposerAndCancelClearsIt() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        String text = "Cảm ơn Mai! Mình gửi bản cập nhật nhé.";
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Mai")).perform(click()));
            eventually(() -> onView(allOf(withId(R.id.chat_bubble), withText(text))).perform(longClick()));
            onView(withText(R.string.chat_reply)).perform(click());
            eventually(() -> onView(withId(R.id.chat_reply_composer)).check(matches(isDisplayed())));

            onView(withId(R.id.chat_reply_cancel)).perform(click());
            eventually(() -> onView(withId(R.id.chat_reply_composer)).check(matches(not(isDisplayed()))));
        }
    }

    @Test public void forwardActionOpensForwardTargetSheet() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        String text = "Tin nhắn này cần gửi lại.";
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Mai")).perform(click()));
            eventually(() -> onView(allOf(withId(R.id.chat_bubble), withText(text))).perform(longClick()));
            onView(withText(R.string.chat_forward)).perform(click());
            eventually(() -> onView(withId(R.id.forward_sheet_title)).check(matches(isDisplayed())));
            onView(withId(R.id.forward_list)).check(matches(isDisplayed()));
        }
    }

    @Test public void typingAtSignInGroupShowsMentionSuggestions() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            eventually(() -> onView(withText("Đội Android")).perform(click()));
            eventually(() -> onView(withId(R.id.chat_input)).perform(replaceText("@"), closeSoftKeyboard()));
            eventually(() -> onView(withId(R.id.chat_mention_list)).check(matches(isDisplayed())));
        }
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
