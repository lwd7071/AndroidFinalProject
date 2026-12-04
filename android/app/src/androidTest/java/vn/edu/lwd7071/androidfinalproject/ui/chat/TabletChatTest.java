package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class TabletChatTest {
    @Test public void selectsTwoChatsAndRestoresDraftAfterRotation() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        assumeTrue(BuildConfig.DEMO_INBOX && app.getResources().getConfiguration().smallestScreenWidthDp >= 600);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.inbox_select_conversation)).check(matches(isDisplayed()));
            eventually(() -> onView(withText("Mai")).perform(click()));
            onView(withId(R.id.chat_pane_title)).check(matches(withText("Mai")));
            onView(withId(R.id.inbox_list)).check(matches(isDisplayed()));
            onView(withText("An")).perform(click());
            onView(withId(R.id.chat_pane_title)).check(matches(withText("An")));
            onView(withId(R.id.chat_input)).perform(click(), replaceText("Tablet draft"));
            onView(withId(R.id.chat_send)).check(matches(isCompletelyDisplayed()));
            capture(app, "tablet-inbox-chat");
            scenario.onActivity(activity -> activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            scenario.recreate();
            eventually(() -> onView(withId(R.id.chat_input)).check(matches(withText("Tablet draft"))));
            onView(withId(R.id.chat_pane_title)).check(matches(withText("An")));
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
