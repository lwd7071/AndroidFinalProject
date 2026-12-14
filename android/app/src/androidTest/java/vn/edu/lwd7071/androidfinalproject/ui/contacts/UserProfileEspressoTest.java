package vn.edu.lwd7071.androidfinalproject.ui.contacts;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.not;

import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

@RunWith(AndroidJUnit4.class)
public final class UserProfileEspressoTest {
    @Test public void userProfileDisplaysPhoneAndCallActionButton() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.contactsFragment)).perform(click());
            eventually(() -> onView(withText("Mai")).perform(click()));
            eventually(() -> onView(withId(R.id.text_profile_name)).check(matches(withText("Mai"))));
            onView(withId(R.id.text_profile_phone)).check(matches(isDisplayed()));
            onView(withId(R.id.text_profile_phone)).check(matches(not(withText("null"))));
            onView(withId(R.id.button_message)).check(matches(isDisplayed()));
            onView(withId(R.id.button_call)).check(matches(isDisplayed()));
        }
    }

    private static void eventually(Runnable check) {
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (true) {
            try { check.run(); return; }
            catch (AssertionError | NoMatchingViewException pending) {
                if (SystemClock.elapsedRealtime() >= deadline) throw pending;
                SystemClock.sleep(40);
            }
        }
    }
}
