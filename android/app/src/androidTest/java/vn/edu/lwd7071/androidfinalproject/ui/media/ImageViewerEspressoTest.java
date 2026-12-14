package vn.edu.lwd7071.androidfinalproject.ui.media;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.not;

import androidx.navigation.fragment.NavHostFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

@RunWith(AndroidJUnit4.class)
public final class ImageViewerEspressoTest {
    @Test public void togglesToolbarAndPreservesVisibilityAcrossRecreation() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                var host = (NavHostFragment) activity.getSupportFragmentManager().findFragmentById(R.id.nav_host);
                var args = new ImageViewerFragmentArgs.Builder()
                        .setDrawableRes(R.drawable.demo_chat_photo)
                        .setTitle("Mountain")
                        .setSubtitle("Mai · 10:30")
                        .setShareText("https://example.com/mountain.jpg")
                        .build().toBundle();
                host.getNavController().navigate(R.id.imageViewerFragment, args);
            });
            onView(withId(R.id.image_viewer_photo)).check(matches(isDisplayed()));
            onView(withId(R.id.image_viewer_toolbar)).check(matches(isDisplayed()));
            onView(withId(R.id.image_viewer_title)).check(matches(withText("Mountain")));
            onView(withId(R.id.image_viewer_share)).check(matches(isDisplayed()));

            onView(withId(R.id.image_viewer_photo)).perform(click());
            onView(withId(R.id.image_viewer_toolbar)).check(matches(not(isDisplayed())));

            scenario.recreate();
            onView(withId(R.id.image_viewer_photo)).check(matches(isDisplayed()));
            onView(withId(R.id.image_viewer_toolbar)).check(matches(not(isDisplayed())));

            onView(withId(R.id.image_viewer_photo)).perform(click());
            onView(withId(R.id.image_viewer_toolbar)).check(matches(isDisplayed()));
        }
    }

    @Test public void missingImageSourceShowsErrorAndRetryButton() {
        Assume.assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                var host = (NavHostFragment) activity.getSupportFragmentManager().findFragmentById(R.id.nav_host);
                var args = new ImageViewerFragmentArgs.Builder()
                        .setTitle("Broken")
                        .build().toBundle();
                host.getNavController().navigate(R.id.imageViewerFragment, args);
            });
            onView(withId(R.id.image_viewer_error)).check(matches(isDisplayed()));
            onView(withId(R.id.image_viewer_retry)).check(matches(isDisplayed()));
        }
    }
}
