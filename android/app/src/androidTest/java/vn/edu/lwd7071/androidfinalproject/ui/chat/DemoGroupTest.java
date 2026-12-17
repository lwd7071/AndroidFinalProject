package vn.edu.lwd7071.androidfinalproject.ui.chat;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isPlatformPopup;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.not;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class DemoGroupTest {
    @Test public void createsAddsAndLeavesGroupAndMemberCannotManage() throws Exception {
        assumeTrue(BuildConfig.DEMO_INBOX);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            TabletChatTest.eventually(() -> onView(withText("Đội Android")).perform(click()));
            onView(withId(R.id.chat_group_info)).perform(click());
            TabletChatTest.eventually(() -> onView(withId(R.id.group_leave)).check(matches(isDisplayed())));
            onView(withId(R.id.group_add_members)).check(matches(not(isDisplayed())));
            onView(withId(R.id.group_rename)).check(matches(not(isDisplayed())));
            TabletChatTest.capture(ApplicationProvider.getApplicationContext(), "phone-group-member-no-admin-actions");
            androidx.test.espresso.Espresso.pressBack();
            if (ApplicationProvider.getApplicationContext().getResources().getConfiguration().smallestScreenWidthDp < 600) {
                androidx.test.espresso.Espresso.pressBack();
            }
            TabletChatTest.eventually(() -> onView(withId(R.id.inbox_list)).check(matches(isDisplayed())));
            onView(withId(R.id.contactsFragment)).perform(click());
            TabletChatTest.eventually(() -> onView(withId(R.id.action_contacts_more)).perform(click()));
            onView(withText(R.string.group_create)).inRoot(isPlatformPopup()).perform(click());
            onView(withId(R.id.group_submit)).check(matches(not(isEnabled())));
            onView(withId(R.id.group_name_input)).perform(replaceText("TV3 local"), closeSoftKeyboard());
            onView(withText("Mai")).perform(click());
            onView(withId(R.id.group_submit)).check(matches(not(isEnabled())));
            onView(withText("An")).perform(click());
            TabletChatTest.capture(ApplicationProvider.getApplicationContext(), "phone-create-group");
            onView(withId(R.id.group_submit)).perform(click());
            TabletChatTest.eventually(() -> onView(withId(R.id.chat_group_info)).perform(click()));
            TabletChatTest.eventually(() -> onView(withId(R.id.group_add_members)).perform(click()));
            TabletChatTest.eventually(() -> onView(withText("Bảo")).perform(click()));
            TabletChatTest.capture(ApplicationProvider.getApplicationContext(), "phone-add-group-member");
            onView(withId(R.id.group_submit)).perform(click());
            TabletChatTest.eventually(() -> onView(withText("Bảo")).check(matches(isDisplayed())));
            TabletChatTest.capture(ApplicationProvider.getApplicationContext(), "phone-group-info");
            onView(withId(R.id.group_leave)).perform(scrollTo(), click());
            onView(withId(android.R.id.button1)).perform(click());
            TabletChatTest.eventually(() -> onView(withId(R.id.inbox_list)).check(matches(isDisplayed())));
            onView(withText("TV3 local")).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist());
        }
    }
}
