package vn.edu.lwd7071.androidfinalproject.ui.inbox;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import android.os.SystemClock;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

@RunWith(AndroidJUnit4.class)
public final class InboxE2eTest {
    private final String key = "InboxE2E-" + UUID.randomUUID();
    private final String groupId = key + "-group";
    private final String directId = key + "-direct";
    private final String peerId = key + "-peer";
    private final String groupTitle = "Đội Android " + key;
    private final String peerTitle = "Mai " + key;
    private final String preview = "Lịch họp " + key;
    private final String directPreview = "Xin chào " + key;
    private ChatDatabase database;

    @Before public void seedRoom() {
        assumeTrue("Enable demoInbox to exercise Inbox with the local Room fixture", BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        database = app.container().database();
        long now = System.currentTimeMillis();
        database.runInTransaction(() -> {
            database.users().upsert(new UserEntity(peerId, null, "0900000000", peerTitle, null, 0));
            database.conversations().upsert(new ConversationEntity(groupId, "GROUP", groupTitle,
                    null, null, preview, "TEXT", peerId, now, null, 2, true));
            database.conversations().upsert(new ConversationEntity(directId, "DIRECT", null,
                    null, peerId, directPreview, "TEXT", peerId, now - 1, null, 0, true));
        });
    }

    @After public void removeFixtures() {
        if (database == null) return;
        database.runInTransaction(() -> {
            database.conversations().delete(groupId);
            database.conversations().delete(directId);
            database.getOpenHelper().getWritableDatabase().execSQL("DELETE FROM users WHERE uid = ?",
                    new Object[]{peerId});
        });
    }

    @Test public void roomOrderBadgePreviewSearchAndUnreadFilter() {
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            search(key);
            eventually(() -> onView(withId(R.id.inbox_list)).check((view, missing) -> {
                if (missing != null) throw missing;
                assertEquals(2, ((RecyclerView) view).getAdapter().getItemCount());
            }));
            scenario.onActivity(activity -> {
                RecyclerView list = activity.findViewById(R.id.inbox_list);
                var first = list.findViewHolderForAdapterPosition(0);
                var second = list.findViewHolderForAdapterPosition(1);
                assertEquals(groupTitle, ((android.widget.TextView) first.itemView.findViewById(R.id.inbox_title)).getText().toString());
                assertEquals(peerTitle, ((android.widget.TextView) second.itemView.findViewById(R.id.inbox_title)).getText().toString());
            });
            onView(withText(peerTitle + ": " + preview)).check(matches(isDisplayed()));
            onView(allOf(withId(R.id.inbox_count), withText("2"), isDisplayed()))
                    .check(matches(isDisplayed()));
            onView(withId(R.id.inbox_unread)).perform(scrollTo(), click());
            eventually(() -> onView(withId(R.id.inbox_list)).check((view, missing) -> {
                if (missing != null) throw missing;
                assertEquals(1, ((RecyclerView) view).getAdapter().getItemCount());
            }));
            search(directPreview);
            onView(withText(R.string.inbox_no_matches)).check(matches(isDisplayed()));
            onView(withId(R.id.inbox_all)).perform(scrollTo(), click());
            search("  LỊCH HỌP " + key + "  ");
            eventually(() -> onView(withText(groupTitle)).check(matches(isDisplayed())));
        }
    }

    @Test public void opensExactConversationAndRestoresFiltersThenOpensContacts() {
        var app = ApplicationProvider.getApplicationContext();
        assumeTrue(app.getResources().getConfiguration().smallestScreenWidthDp < 600);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            search(key);
            onView(withId(R.id.inbox_unread)).perform(scrollTo(), click());
            eventually(() -> onView(withText(groupTitle)).check(matches(isDisplayed())));
            scenario.recreate();
            onView(withId(R.id.inbox_search)).check(matches(withText(key)));
            onView(withId(R.id.inbox_unread)).check(matches(isChecked()));
            eventually(() -> onView(withText(groupTitle)).perform(click()));
            scenario.onActivity(activity -> {
                var nav = ((NavHostFragment) activity.getSupportFragmentManager()
                        .findFragmentById(R.id.nav_host)).getNavController();
                assertEquals(R.id.inboxChatFragment, nav.getCurrentDestination().getId());
                assertEquals(groupId, nav.getCurrentBackStackEntry().getArguments().getString("conversationId"));
            });
            pressBack();
            onView(withId(R.id.inbox_unread)).check(matches(isChecked()));
            onView(withId(R.id.inbox_new_message)).perform(click());
            scenario.onActivity(activity -> assertEquals(R.id.contactsFragment,
                    ((NavHostFragment) activity.getSupportFragmentManager().findFragmentById(R.id.nav_host))
                            .getNavController().getCurrentDestination().getId()));
        }
    }

    private static void search(String text) {
        onView(withId(R.id.inbox_search)).perform(replaceText(text));
    }

    // Espresso synchronizes the UI thread, not Room / ListAdapter background executors.
    private static void eventually(Runnable assertion) {
        long deadline = SystemClock.elapsedRealtime() + 5_000;
        while (true) {
            try {
                assertion.run();
                return;
            } catch (AssertionError | NoMatchingViewException pending) {
                if (SystemClock.elapsedRealtime() >= deadline) throw pending;
                SystemClock.sleep(40);
            }
        }
    }
}
