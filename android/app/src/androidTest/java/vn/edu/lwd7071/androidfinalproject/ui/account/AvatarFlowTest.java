package vn.edu.lwd7071.androidfinalproject.ui.account;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.widget.ImageView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.Source;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.data.repository.AuthRepository.SessionState;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

@RunWith(AndroidJUnit4.class)
public final class AvatarFlowTest {
    private static final String OWNER = "phase2-sync@example.test", PEER = "phase2-peer@example.test";
    private static final int SYNTHETIC = 0xff19a885;

    @Test public void previewCancelSaveAndSeeAvatarAcrossSessions() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && BuildConfig.PHASE2_LOCAL_API);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                    app.getPackageName(), android.Manifest.permission.POST_NOTIFICATIONS);
        }
        File image = File.createTempFile("avatar-test", ".jpg", app.getCacheDir());
        Bitmap bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(SYNTHETIC);
        try (var out = new FileOutputStream(image)) { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)); }
        bitmap.recycle();
        try {
            String owner = signIn(app, OWNER);
            var doc = app.container().firestore().collection("users").document(owner);
            String old = Tasks.await(doc.get(Source.SERVER), 10, TimeUnit.SECONDS).getString("avatarUrl");
            try (var scenario = ActivityScenario.launch(MainActivity.class)) {
                onView(withId(R.id.profileFragment)).perform(click());
                onView(withId(R.id.account_primary)).perform(click());
                // Inject the picker result, not the upload: all app/API/Firestore code after selection is real.
                preview(scenario, Uri.fromFile(image));
                capture(app, "01-avatar-preview");
                onView(withId(android.R.id.button2)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
                assertEquals(old, Tasks.await(doc.get(Source.SERVER), 10, TimeUnit.SECONDS).getString("avatarUrl"));
                capture(app, "02-avatar-cancel");
                preview(scenario, Uri.fromFile(image));
                onView(withId(android.R.id.button1)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
                awaitAvatar(scenario, R.id.account_avatar);
                String saved = Tasks.await(doc.get(Source.SERVER), 10, TimeUnit.SECONDS).getString("avatarUrl");
                assertNotEquals(old, saved);
                capture(app, "03-avatar-saved");
                preview(scenario, Uri.fromFile(new File(app.getCacheDir(), "missing-avatar.jpg")));
                onView(withId(android.R.id.button1)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
                awaitInvalidImage(scenario);
                assertEquals(saved, Tasks.await(doc.get(Source.SERVER), 10, TimeUnit.SECONDS).getString("avatarUrl"));
                awaitAvatar(scenario, R.id.account_avatar);
                capture(app, "06-avatar-invalid-image-keeps-old");
                pressBack();
                awaitAvatar(scenario, R.id.profile_avatar);
            }
            signOut(app);
            signIn(app, PEER);
            try (var scenario = ActivityScenario.launch(MainActivity.class)) {
                onView(withId(R.id.contactsFragment)).perform(click());
                onView(androidx.test.espresso.matcher.ViewMatchers.withText("Sync test")).perform(click());
                awaitAvatar(scenario, R.id.text_profile_avatar);
                capture(app, "04-avatar-visible-to-peer");
            }
            signOut(app);
            signIn(app, OWNER);
            try (var scenario = ActivityScenario.launch(MainActivity.class)) {
                onView(withId(R.id.profileFragment)).perform(click());
                awaitAvatar(scenario, R.id.profile_avatar);
                capture(app, "05-avatar-after-login");
            }
        } finally { signOut(app); image.delete(); }
    }

    private static void preview(ActivityScenario<MainActivity> scenario, Uri uri) {
        scenario.onActivity(activity -> {
            var host = activity.getSupportFragmentManager().findFragmentById(R.id.nav_host);
            ((AccountFragment) host.getChildFragmentManager().getPrimaryNavigationFragment()).previewAvatar(uri);
        });
    }

    private static String signIn(ChatApplication app, String email) throws Exception {
        var ready = new java.util.concurrent.CompletableFuture<Void>();
        var observer = new androidx.lifecycle.Observer<SessionState>() {
            @Override public void onChanged(SessionState state) { if (state == SessionState.READY) ready.complete(null); }
        };
        onMain(() -> app.container().accounts().observeSession().observeForever(observer));
        try {
            var user = Tasks.await(app.container().auth().signInWithEmailAndPassword(email, "phase2-emulator-only"), 15, TimeUnit.SECONDS).getUser();
            ready.get(20, TimeUnit.SECONDS);
            return user.getUid();
        } finally { onMain(() -> app.container().accounts().observeSession().removeObserver(observer)); }
    }

    private static void signOut(ChatApplication app) throws Exception {
        var done = new java.util.concurrent.CompletableFuture<Object>();
        onMain(() -> app.container().accounts().signOut(done::complete));
        assertTrue(done.get(15, TimeUnit.SECONDS) instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<?>);
    }

    private static void awaitAvatar(ActivityScenario<MainActivity> scenario, int viewId) throws Exception {
        AtomicBoolean found = new AtomicBoolean();
        for (int i = 0; i < 150; i++) {
            scenario.onActivity(activity -> {
                ImageView image = activity.findViewById(viewId);
                if (image != null && image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable drawable) {
                    Bitmap bitmap = drawable.getBitmap();
                    int pixel = bitmap.getPixel(bitmap.getWidth() / 2, bitmap.getHeight() / 2);
                    found.set(Color.green(pixel) > 130 && Color.red(pixel) < 55);
                }
            });
            if (found.get()) return;
            Thread.sleep(100);
        }
        fail("Uploaded image was not rendered in view " + viewId);
    }

    private static void awaitInvalidImage(ActivityScenario<MainActivity> scenario) throws Exception {
        AtomicBoolean found = new AtomicBoolean();
        for (int i = 0; i < 150; i++) {
            scenario.onActivity(activity -> {
                android.widget.TextView status = activity.findViewById(R.id.account_status);
                found.set(status != null && status.isShown()
                        && activity.getString(R.string.account_invalid_avatar).contentEquals(status.getText()));
            });
            if (found.get()) return;
            Thread.sleep(100);
        }
        fail("Invalid image error was not shown");
    }

    private static void capture(ChatApplication app, String name) throws Exception {
        if (!"true".equals(InstrumentationRegistry.getArguments().getString("captureAvatar"))) return;
        android.os.SystemClock.sleep(500);
        var directory = new File(app.getExternalFilesDir(null), "tv2-avatar");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        var screenshot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull(screenshot);
        try (var stream = new FileOutputStream(new File(directory, name + ".png"))) {
            assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally { screenshot.recycle(); }
    }

    private static void onMain(Runnable operation) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(operation);
    }
}
