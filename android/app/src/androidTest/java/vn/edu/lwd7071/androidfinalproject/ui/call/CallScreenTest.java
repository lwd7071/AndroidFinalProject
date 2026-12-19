package vn.edu.lwd7071.androidfinalproject.ui.call;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;

import android.content.Intent;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.R;

@RunWith(AndroidJUnit4.class)
public class CallScreenTest {
    @Test public void incomingCallShowsAnswerAndDecline() {
        var context = ApplicationProvider.getApplicationContext();
        var intent = new Intent(context, CallActivity.class)
                .putExtra(CallActivity.CALL_ID, "ui-preview")
                .putExtra(CallActivity.KIND, "VIDEO");
        try (var scenario = ActivityScenario.launch(intent)) {
            onView(withContentDescription(R.string.convo_call_accept)).check(matches(isDisplayed()));
            onView(withContentDescription(R.string.convo_call_decline)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> ((CallActivity) activity).showInCallControls());
            onView(withContentDescription(R.string.convo_call_mute)).check(matches(isDisplayed()));
            onView(withContentDescription(R.string.convo_call_camera_off)).check(matches(isDisplayed()));
            onView(withContentDescription(R.string.convo_call_flip)).check(matches(isDisplayed()));
            onView(withContentDescription(R.string.convo_call_end)).check(matches(isDisplayed()));
        }
    }

    @Test public void voiceCallShowsSpeakerControl() {
        var context = ApplicationProvider.getApplicationContext();
        var intent = new Intent(context, CallActivity.class)
                .putExtra(CallActivity.CALL_ID, "ui-preview")
                .putExtra(CallActivity.KIND, "AUDIO");
        try (var scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> ((CallActivity) activity).showInCallControls());
            onView(withContentDescription(R.string.convo_call_mute)).check(matches(isDisplayed()));
            onView(withContentDescription(R.string.convo_call_speaker_on)).check(matches(isDisplayed()));
            onView(withContentDescription(R.string.convo_call_end)).check(matches(isDisplayed()));
        }
    }
}
