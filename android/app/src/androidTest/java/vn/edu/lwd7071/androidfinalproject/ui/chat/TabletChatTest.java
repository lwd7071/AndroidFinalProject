package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.os.ParcelFileDescriptor;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.fragment.NavHostFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isPlatformPopup;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class TabletChatTest {
    @Test public void createsGroupFromContactsWithUnreadFilterAndClearsPaneAfterLeaving() {
        Context app = ApplicationProvider.getApplicationContext();
        assumeTrue(BuildConfig.DEMO_INBOX && app.getResources().getConfiguration().smallestScreenWidthDp >= 600);
        String title = "Tablet group " + UUID.randomUUID();
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.inbox_unread)).perform(scrollTo(), click());
            onView(withId(R.id.inbox_unread)).check(matches(isChecked()));
            onView(withId(R.id.inbox_new_message)).perform(click());
            onView(withId(R.id.action_contacts_more)).perform(click());
            onView(withText(R.string.group_create)).inRoot(isPlatformPopup()).perform(click());
            onView(withId(R.id.group_name_input)).perform(replaceText(title), closeSoftKeyboard());
            eventually(() -> onView(withText("Mai")).perform(click()));
            onView(withId(R.id.group_submit)).check(matches(not(isEnabled())));
            onView(withText("An")).perform(click());
            onView(withId(R.id.group_submit)).perform(click());
            eventually(() -> onView(withId(R.id.chat_pane_title)).check(matches(withText(title))));
            scenario.onActivity(activity -> assertEquals(R.id.inboxFragment,
                    ((NavHostFragment) activity.getSupportFragmentManager().findFragmentById(R.id.nav_host))
                            .getNavController().getCurrentDestination().getId()));
            onView(withId(R.id.inbox_list)).check(matches(isDisplayed()));
            onView(withId(R.id.inbox_unread)).check(matches(isChecked()));
            scenario.recreate();
            eventually(() -> onView(withId(R.id.chat_pane_title)).check(matches(withText(title))));
            onView(withId(R.id.inbox_list)).check(matches(isDisplayed()));
            onView(withId(R.id.inbox_unread)).check(matches(isChecked()));
            onView(withId(R.id.chat_group_info)).perform(click());
            eventually(() -> onView(withId(R.id.group_leave)).perform(click()));
            onView(withId(android.R.id.button1)).perform(click());
            eventually(() -> onView(withId(R.id.inbox_select_conversation)).check(matches(isDisplayed())));
            onView(withId(R.id.inbox_unread)).check(matches(isChecked()));
            onView(withId(R.id.chat_pane_title)).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist());
        }
    }

    @Test public void selectsTwoChatsAndRestoresDraftAfterRotation() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        assumeTrue(BuildConfig.DEMO_INBOX && app.getResources().getConfiguration().smallestScreenWidthDp >= 600);
        String previousIme = shell("settings get secure show_ime_with_hard_keyboard");
        shell("settings put secure show_ime_with_hard_keyboard 1");
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.inbox_select_conversation)).check(matches(isDisplayed()));
            eventually(() -> onView(withText("Mai")).perform(click()));
            onView(withId(R.id.chat_pane_title)).check(matches(withText("Mai")));
            onView(withId(R.id.inbox_list)).check(matches(isDisplayed()));
            onView(withText("An")).perform(click());
            onView(withId(R.id.chat_pane_title)).check(matches(withText("An")));
            capture(app, "tablet-inbox-chat");
            onView(withId(R.id.chat_input)).perform(click(), replaceText("Tablet draft"));
            scenario.onActivity(activity -> WindowCompat.getInsetsController(activity.getWindow(),
                    activity.findViewById(R.id.chat_input)).show(WindowInsetsCompat.Type.ime()));
            eventually(() -> scenario.onActivity(activity -> {
                var insets = ViewCompat.getRootWindowInsets(activity.findViewById(R.id.main_root));
                assertTrue("The on-screen keyboard must be open", insets != null
                        && insets.isVisible(WindowInsetsCompat.Type.ime()));
            }));
            onView(withId(R.id.chat_input)).check(matches(isCompletelyDisplayed()));
            onView(withId(R.id.chat_send)).check(matches(isCompletelyDisplayed()));
            capture(app, "tablet-with-keyboard");
            scenario.onActivity(activity -> activity.setRequestedOrientation(
                    activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE
                            ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            scenario.recreate();
            eventually(() -> onView(withId(R.id.chat_input)).check(matches(withText("Tablet draft"))));
            onView(withId(R.id.chat_pane_title)).check(matches(withText("An")));
        } finally {
            shell("null".equals(previousIme) ? "settings delete secure show_ime_with_hard_keyboard"
                    : "settings put secure show_ime_with_hard_keyboard " + previousIme);
        }
    }

    private static String shell(String command) throws Exception {
        try (var in = new ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command))) {
            var output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            for (int count; (count = in.read(buffer)) != -1;) output.write(buffer, 0, count);
            return output.toString("UTF-8").trim();
        }
    }

    static void capture(Context app, String name) throws Exception {
        if (!"true".equals(InstrumentationRegistry.getArguments().getString("captureTv3"))) return;
        var directory = new File(app.getExternalFilesDir(null), "tv3-smoke");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        var image = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        try (var out = new FileOutputStream(new File(directory, name + ".png"))) {
            assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out));
        } finally {
            image.recycle();
        }
    }

    static void eventually(Runnable assertion) {
        long deadline = SystemClock.uptimeMillis() + 8000;
        while (true) {
            try { assertion.run(); return; }
            catch (AssertionError | androidx.test.espresso.NoMatchingViewException pending) {
                if (SystemClock.uptimeMillis() >= deadline) throw pending;
                SystemClock.sleep(75);
            }
        }
    }
}
