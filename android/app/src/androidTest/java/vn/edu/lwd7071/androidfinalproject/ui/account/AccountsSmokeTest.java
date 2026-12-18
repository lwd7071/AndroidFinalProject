package vn.edu.lwd7071.androidfinalproject.ui.account;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isPlatformPopup;
import static androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.not;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.lifecycle.Lifecycle;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.Source;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.AuthRepository.SessionState;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;
import vn.edu.lwd7071.androidfinalproject.data.repository.ResultCallback;
import vn.edu.lwd7071.androidfinalproject.di.AppContainer;
import vn.edu.lwd7071.androidfinalproject.model.User;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;

@RunWith(AndroidJUnit4.class)
public final class AccountsSmokeTest {
    private static final String PASSWORD = "demo-password";
    private static final String NEW_PASSWORD = "new-demo-password";
    private AppContainer container;
    private FirebaseAccounts accounts;

    @Test public void verifiesEmailAndResetsPasswordThroughFirebase() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            shell("pm grant " + app.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        }
        container = app.container();
        onMain(() -> accounts = container.accounts());
        success(call(accounts::signOut));
        String email = email();
        String phone = "0" + ThreadLocalRandom.current().nextInt(100_000_000, 990_000_000);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            awaitView(scenario, R.id.account_forgot_password, android.view.View::isShown);
            onView(withId(R.id.account_secondary)).perform(scrollTo(), click());
            input(R.id.input_name, "Email Verification");
            input(R.id.input_email, email);
            input(R.id.input_phone, phone);
            input(R.id.input_password, PASSWORD);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            awaitView(scenario, R.id.bottom_navigation, android.view.View::isShown, 45);
            emailActionCode(email, "VERIFY_EMAIL");

            onView(withId(R.id.profileFragment)).perform(click());
            awaitView(scenario, R.id.profile_email_verification, android.view.View::isShown);
            onView(withId(R.id.profile_email_verification)).check(matches(withText(R.string.account_email_unverified)));
            onView(withId(R.id.account_resend_verification)).perform(scrollTo(), click());
            awaitView(scenario, R.id.account_resend_verification, android.view.View::isEnabled);
            String verification = emailActionCode(email, "VERIFY_EMAIL");
            scenario.moveToState(Lifecycle.State.STARTED);
            Tasks.await(container.auth().applyActionCode(verification), 30, TimeUnit.SECONDS);
            scenario.moveToState(Lifecycle.State.RESUMED);
            awaitView(scenario, R.id.profile_email_verification, view -> view.getContext()
                    .getString(R.string.account_email_verified).contentEquals(((android.widget.TextView) view).getText()));
            onView(withId(R.id.account_resend_verification)).check(matches(not(isDisplayed())));

            success(call(accounts::signOut));
            awaitView(scenario, R.id.account_forgot_password, android.view.View::isShown);
            input(R.id.input_email, email);
            onView(withId(R.id.account_forgot_password)).perform(scrollTo(), click());
            onView(withId(R.id.input_email)).check(matches(withText(email)));
            onView(withId(R.id.input_password)).check(matches(not(isDisplayed())));
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            status(scenario, R.string.account_reset_requested);
            String reset = emailActionCode(email, "PASSWORD_RESET");
            Tasks.await(container.auth().confirmPasswordReset(reset, NEW_PASSWORD), 30, TimeUnit.SECONDS);

            input(R.id.input_email, email());
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            status(scenario, R.string.account_reset_requested);
            onView(withId(R.id.account_secondary)).perform(scrollTo(), click());
            input(R.id.input_email, email);
            input(R.id.input_password, NEW_PASSWORD);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            awaitView(scenario, R.id.bottom_navigation, android.view.View::isShown, 45);

            onView(withId(R.id.settingsFragment)).perform(click());
            onView(withId(R.id.settings_reset_password)).perform(scrollTo(), click());
            onView(withId(android.R.id.message)).check(matches(withText(
                    app.getString(R.string.settings_reset_confirmation, email))));
            onView(withId(android.R.id.button1)).perform(click());
            emailActionCode(email, "PASSWORD_RESET");
            onView(withText(R.string.account_reset_requested)).check(matches(isDisplayed()));
            onView(withId(android.R.id.button2)).perform(click());
            onView(withId(R.id.settings_reset_password)).check(matches(isDisplayed()));
        } finally {
            call(accounts::signOut);
        }
    }

    private static String emailActionCode(String email, String type) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        do {
            String code = findEmailActionCode(email, type);
            if (code != null) return code;
            Thread.sleep(250);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("No " + type + " email action generated by Firebase Auth Emulator");
    }

    private static String findEmailActionCode(String email, String type) throws Exception {
        var endpoint = URI.create("http://10.0.2.2:9099/emulator/v1/projects/demo-android-final-project/oobCodes");
        var connection = (HttpURLConnection) endpoint.toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        try (var stream = connection.getInputStream(); var data = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int size; (size = stream.read(buffer)) != -1;) data.write(buffer, 0, size);
            var codes = new JSONObject(new String(data.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("oobCodes");
            for (int i = codes.length() - 1; i >= 0; i--) {
                var code = codes.getJSONObject(i);
                if (email.equals(code.getString("email")) && type.equals(code.getString("requestType"))) {
                    return code.getString("oobCode");
                }
            }
        } finally {
            connection.disconnect();
        }
        return null;
    }

    @Test public void loginRetainsInputAfterRecreation() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        onMain(() -> accounts = app.container().accounts());
        success(call(accounts::signOut));
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            awaitView(scenario, R.id.input_email, android.view.View::isShown);
            onView(withId(R.id.account_primary)).check(matches(not(isEnabled())));
            String email = "login-draft@example.test";
            onView(withId(R.id.input_email)).perform(replaceText(email));
            onView(withId(R.id.input_password)).perform(replaceText(PASSWORD));
            scenario.recreate();
            awaitView(scenario, R.id.input_email, android.view.View::isShown);
            onView(withId(R.id.input_email)).check(matches(withText(email)));
            scenario.onActivity(activity -> {
                var password = (android.widget.EditText) activity.findViewById(R.id.input_password);
                assertTrue(PASSWORD.contentEquals(password.getText()));
                assertTrue(password.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod);
            });
            onView(withId(R.id.account_primary)).check(matches(isEnabled()));
        }
    }

    @Test public void registerRecoverEditFindAddAndIsolateSessions() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        container = app.container();
        onMain(() -> accounts = container.accounts());
        success(call(accounts::signOut));
        String emailA = email(), emailB = email(), duplicate = email();
        int seed = ThreadLocalRandom.current().nextInt(100_000_000, 990_000_000);
        String phoneA = "0" + seed, phoneB = "0" + (seed + 1), nextPhone = "0" + (seed + 2);
        try {
            User a = success(this.<User>call(cb -> accounts.register(emailA, PASSWORD, "Alice", phoneA, cb)));
            assertEquals(emailA, a.email());
            success(call(accounts::signOut));
            assertNull(container.database().users().find(a.uid()));

            assertCode("PHONE_ALREADY_EXISTS", this.<User>call(cb -> accounts.register(duplicate, PASSWORD, "Duplicate", phoneA, cb)));
            assertNull(container.auth().getCurrentUser());
            assertTrue(this.<User>call(cb -> accounts.signIn(duplicate, PASSWORD, cb)) instanceof ApiResult.Failure<?>);

            // Seed an Auth-only account to reproduce an interrupted signup without flaky network timing.
            Tasks.await(container.auth().createUserWithEmailAndPassword(emailB, PASSWORD), 20, TimeUnit.SECONDS);
            success(call(accounts::signOut));
            assertCode("PROFILE_REQUIRED", this.<User>call(cb -> accounts.signIn(emailB, PASSWORD, cb)));
            User b = success(this.<User>call(cb -> accounts.completeProfile("Bình", phoneB, cb)));
            assertCode("PHONE_ALREADY_EXISTS", this.<Void>call(cb -> accounts.updateProfile("Bình", phoneA, cb)));
            assertEquals(phoneB, container.database().users().find(b.uid()).phone());
            success(this.<Void>call(cb -> accounts.updateProfile("Bình mới", nextPhone, cb)));
            assertFalse(Tasks.await(container.firestore().collection("phone_index").document(phoneB)
                    .get(Source.SERVER), 20, TimeUnit.SECONDS).exists());
            assertEquals(b.uid(), Tasks.await(container.firestore().collection("phone_index").document(nextPhone)
                    .get(Source.SERVER), 20, TimeUnit.SECONDS).getString("uid"));

            String withCountryCode = "+84 " + phoneA.substring(1);
            User peer = success(this.<User>call(cb -> accounts.findByPhone(withCountryCode, cb)));
            assertEquals(a.uid(), peer.uid());
            assertNull(peer.email());
            assertCode("SELF_CONTACT", this.<User>call(cb -> accounts.findByPhone(nextPhone, cb)));
            success(this.<Void>call(cb -> accounts.addContact(peer.uid(), cb)));
            assertEquals(peer.uid(), container.database().contacts().list().get(0).user().uid());
            assertCode("CONTACT_EXISTS", this.<Void>call(cb -> accounts.addContact(peer.uid(), cb)));
            Tasks.await(container.firestore().disableNetwork(), 10, TimeUnit.SECONDS);
            try {
                assertCode("UNAVAILABLE", this.<User>call(cb -> accounts.findByPhone(phoneA, cb)));
                assertEquals(peer.uid(), container.database().contacts().list().get(0).user().uid());
            } finally {
                Tasks.await(container.firestore().enableNetwork(), 10, TimeUnit.SECONDS);
            }
            success(this.<Void>call(cb -> accounts.changePassword(PASSWORD, NEW_PASSWORD, cb)));
            success(call(accounts::signOut));
            assertTrue(container.database().contacts().list().isEmpty());
            assertNull(container.database().users().find(b.uid()));

            assertTrue(this.<User>call(cb -> accounts.signIn(emailB, PASSWORD, cb)) instanceof ApiResult.Failure<?>);
            assertEquals(b.uid(), success(this.<User>call(cb -> accounts.signIn(emailB, NEW_PASSWORD, cb))).uid());
            await(() -> !container.database().contacts().list().isEmpty());
            success(call(accounts::signOut));
            User alice = success(this.<User>call(cb -> accounts.signIn(emailA, PASSWORD, cb)));
            assertEquals(a.uid(), alice.uid());
            assertTrue(container.database().contacts().list().isEmpty());
        } finally {
            success(call(accounts::signOut));
        }
    }

    @Test public void registrationDoesNotBecomeReadyWhenFirestoreIsOffline() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        container = app.container();
        onMain(() -> accounts = container.accounts());
        success(call(accounts::signOut));
        String email = email();
        String phone = "0" + ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000);
        var seen = new java.util.concurrent.CopyOnWriteArrayList<SessionState>();
        androidx.lifecycle.Observer<SessionState> observer = seen::add;
        onMain(() -> accounts.observeSession().observeForever(observer));
        try {
            // Auth remains online; block Firestore before submitting so the profile transaction fails deterministically.
            Tasks.await(container.firestore().disableNetwork(), 10, TimeUnit.SECONDS);
            var result = this.<User>call(cb -> accounts.register(email, PASSWORD, "Offline TV2", phone, cb));
            assertTrue(result instanceof ApiResult.Failure<?>);
            var authUser = container.auth().getCurrentUser();
            assertNotNull(authUser);
            assertEquals(email, authUser.getEmail());
            assertFalse(seen.contains(SessionState.READY));
            assertFalse(seen.contains(SessionState.NEEDS_PROFILE));
            assertNull(container.database().users().find(authUser.getUid()));
            onMain(() -> assertEquals(phone, accounts.registrationDraft().phone()));
            try (var scenario = ActivityScenario.launch(MainActivity.class)) {
                status(scenario, R.string.account_checking);
                capture(app, "06-registration-offline", () -> onView(withId(R.id.bottom_navigation))
                        .check(matches(not(isDisplayed()))));
                Tasks.await(container.firestore().enableNetwork(), 10, TimeUnit.SECONDS);
                await(() -> seen.contains(SessionState.NEEDS_PROFILE));
                assertFalse(seen.contains(SessionState.READY));
                awaitView(scenario, R.id.input_name, android.view.View::isShown);
                capture(app, "07-complete-profile", () -> {
                    onView(withId(R.id.account_info)).check(matches(withText(email)));
                    onView(withId(R.id.input_name)).check(matches(withText("Offline TV2")));
                    onView(withId(R.id.input_phone)).check(matches(withText(phone)));
                });
                onView(withId(R.id.account_primary)).perform(click());
                awaitView(scenario, R.id.bottom_navigation, android.view.View::isShown);
                capture(app, "08-profile-recovered", () -> onView(withId(R.id.profileFragment)).perform(click()));
                assertEquals(authUser.getUid(), container.database().users().find(authUser.getUid()).uid());
                assertTrue(seen.contains(SessionState.READY));
                onMain(() -> assertNull(accounts.registrationDraft()));
            }
        } finally {
            Tasks.await(container.firestore().enableNetwork(), 10, TimeUnit.SECONDS);
            onMain(() -> accounts.observeSession().removeObserver(observer));
            success(call(accounts::signOut));
        }
    }

    @Test public void formKeepsOnePendingRequestAndReportsProfileRequired() {
        onMain(() -> {
            var vm = new AccountViewModel();
            var fake = new FakeAuthRepository();
            Consumer<ResultCallback<User>> signin = cb -> fake.signIn("smoke@example.test", PASSWORD, cb);
            vm.perform(signin, false, false);
            vm.perform(signin, false, false);
            assertTrue(vm.state().getValue().busy());
            assertEquals(1, fake.profileRequests);
            fake.respond(FakeAuthRepository.SessionState.NEEDS_PROFILE,
                    new ApiResult.Failure<>("PROFILE_REQUIRED", "Complete profile"));
            assertFalse(vm.state().getValue().busy());
            assertEquals("PROFILE_REQUIRED", vm.state().getValue().error());
        });
    }

    @Test public void accountFormSupportsBothLocalesAndLandscapeWithLargeFont() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        onMain(() -> accounts = app.container().accounts());
        success(call(accounts::signOut));
        String phone = "0" + ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000);
        String email = email();
        success(this.<User>call(cb -> accounts.register(email, PASSWORD, "TV2 Demo", phone, cb)));
        var prefs = app.getSharedPreferences("appearance", android.content.Context.MODE_PRIVATE);
        var delegate = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales();
        String font = shell("settings get system font_scale");
        int originalTheme = prefs.getInt("theme", androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            shell("pm grant " + app.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        }
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            waitForAppearance(scenario, null, null, null);
            awaitView(scenario, R.id.bottom_navigation, android.view.View::isShown);
            for (int tab : new int[]{R.id.inboxFragment, R.id.contactsFragment, R.id.profileFragment,
                    R.id.settingsFragment}) {
                onView(withId(tab)).check(matches(isCompletelyDisplayed()));
            }
            var snackbarGoneAfterLaunch = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    var snackbar = activity.findViewById(com.google.android.material.R.id.snackbar_text);
                    snackbarGoneAfterLaunch.set(snackbar == null || !snackbar.isShown());
                });
                return snackbarGoneAfterLaunch.get();
            });
            onView(withId(R.id.settingsFragment)).perform(click());
            awaitView(scenario, R.id.account_language, android.view.View::isShown);
            onView(withId(R.id.account_language)).perform(click());
            onView(withText("English")).perform(click());
            waitForAppearance(scenario, "en", null, null);
            onView(withId(R.id.account_theme)).perform(click());
            onView(withText("Light")).perform(click());
            waitForAppearance(scenario, "en", false, null);
            scenario.recreate();
            waitForAppearance(scenario, "en", false, null);
            scenario.onActivity(activity -> {
                android.widget.TextView version = activity.findViewById(R.id.settings_version);
                android.view.View password = activity.findViewById(R.id.settings_change_password);
                android.view.View language = activity.findViewById(R.id.account_language);
                android.view.View theme = activity.findViewById(R.id.account_theme);
                int minimumRowHeight = Math.round(52 * activity.getResources().getDisplayMetrics().density);
                assertEquals(activity.getString(R.string.settings_version, BuildConfig.VERSION_NAME),
                        version.getText().toString());
                assertTrue(password.getHeight() >= minimumRowHeight);
                assertTrue(language.getHeight() >= minimumRowHeight);
                assertTrue(theme.getHeight() >= minimumRowHeight);
            });
            onView(withId(R.id.profileFragment)).perform(click());
            capture(app, "profile-light-en", () -> {
                onView(withId(R.id.profile_name)).check(matches(withText("TV2 Demo")));
                scenario.onActivity(activity -> {
                    android.view.View edit = activity.findViewById(R.id.account_primary);
                    int minimumRowHeight = Math.round(52 * activity.getResources().getDisplayMetrics().density);
                    assertTrue(edit.getHeight() >= minimumRowHeight);
                    assertNull(activity.findViewById(R.id.account_theme));
                });
            });
            onView(withId(R.id.account_saved_messages)).perform(click());
            var savedMessagesOpened = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    var host = (androidx.navigation.fragment.NavHostFragment) activity
                            .getSupportFragmentManager().findFragmentById(R.id.nav_host);
                    var destination = host.getNavController().getCurrentDestination();
                    savedMessagesOpened.set(destination != null && destination.getId() == R.id.inboxChatFragment);
                });
                return savedMessagesOpened.get();
            });
            androidx.test.espresso.Espresso.pressBack();
            capture(app, "edit-profile-light-en", () -> {
                onView(withId(R.id.account_primary)).perform(click());
                onView(withId(R.id.account_info)).check(matches(withText(email)));
            });
            androidx.test.espresso.Espresso.pressBack();
            onView(withId(R.id.settingsFragment)).perform(click());
            awaitView(scenario, R.id.account_language, android.view.View::isShown);
            onView(withId(R.id.account_language)).perform(click());
            onView(withText("Tiếng Việt")).perform(click());
            waitForAppearance(scenario, "vi", false, null);
            onView(withId(R.id.account_theme)).perform(click());
            onView(withText("Tối")).perform(click());
            waitForAppearance(scenario, "vi", true, null);
            onView(withId(R.id.profileFragment)).perform(click());
            capture(app, "profile-dark-vi", () ->
                    onView(withId(R.id.profile_name)).check(matches(withText("TV2 Demo"))));
            onView(withId(R.id.account_primary)).perform(click());
            onView(withId(R.id.account_primary)).check(matches(withText("Lưu")));
            shell("settings put system font_scale 1.3");
            scenario.onActivity(activity -> activity.setRequestedOrientation(
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            waitForAppearance(scenario, "vi", true, 1.3f);
            capture(app, "edit-profile-dark-vi-landscape-font-1.3", () -> {
                onView(withId(R.id.account_primary)).perform(scrollTo()).check(matches(isDisplayed()));
                onView(withId(R.id.input_name)).check(matches(withText("TV2 Demo")));
            });
        } finally {
            shell(font.equals("null") ? "settings delete system font_scale" : "settings put system font_scale " + font);
            prefs.edit().putInt("theme", originalTheme).apply();
            onMain(() -> {
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(delegate);
                androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(originalTheme);
            });
            success(call(accounts::signOut));
        }
    }

    private static void waitForAppearance(ActivityScenario<MainActivity> scenario, String language,
            Boolean night, Float largeLandscapeFont) throws InterruptedException {
        var ready = new java.util.concurrent.atomic.AtomicBoolean();
        await(() -> {
            scenario.onActivity(activity -> {
                var config = activity.getResources().getConfiguration();
                boolean dark = (config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES;
                ready.set((language == null || config.getLocales().get(0).getLanguage().equals(language))
                        && (night == null || dark == night)
                        && (largeLandscapeFont == null || (Math.abs(config.fontScale - largeLandscapeFont) < 0.01f
                        && config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)));
            });
            return ready.get();
        });
    }

    private static String shell(String command) throws java.io.IOException {
        try (var stream = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command))) {
            var output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), java.nio.charset.StandardCharsets.UTF_8).trim();
        }
    }

    private static void capture(ChatApplication app, String name, Runnable check) throws java.io.IOException {
        check.run();
        if (!"true".equals(InstrumentationRegistry.getArguments().getString("captureTv2"))) return;
        // Wait for the system's rotation animation; configuration may arrive before the window settles.
        android.os.SystemClock.sleep(800);
        var image = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull(image);
        var directory = new java.io.File(app.getExternalFilesDir(null), "tv2-smoke");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        try (var file = new java.io.FileOutputStream(new java.io.File(directory, name + ".png"))) {
            assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file));
        } finally {
            image.recycle();
        }
    }

    @Test public void signedOutUserCanRegisterFromUi() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        onMain(() -> accounts = app.container().accounts());
        success(call(accounts::signOut));
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String peerName = "Peer " + suffix;
        String peerPhone = "0" + ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000);
        success(this.<User>call(cb -> accounts.register(email(), PASSWORD, peerName, peerPhone, cb)));
        success(call(accounts::signOut));
        String ownEmail = email();
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            var login = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    android.widget.Button button = activity.findViewById(R.id.account_primary);
                    login.set(button != null && activity.getString(R.string.login_title).contentEquals(button.getText()));
                });
                return login.get();
            });
            capture(app, "01-sign-in-empty", () -> onView(withId(R.id.account_primary)).check(matches(not(isEnabled()))));
            onView(withId(R.id.account_secondary)).perform(click());
            onView(withId(R.id.account_primary)).check(matches(not(isEnabled())));
            onView(withId(R.id.input_name)).check(matches(isDisplayed())).perform(replaceText("TV2 Smoke"));
            onView(withId(R.id.input_email)).perform(scrollTo(), replaceText(ownEmail));
            String phone = "0" + ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000);
            onView(withId(R.id.input_phone)).perform(scrollTo(), replaceText(phone));
            onView(withId(R.id.input_password)).perform(scrollTo(), replaceText(PASSWORD), closeSoftKeyboard());
            capture(app, "02-registration-form", () -> onView(withId(R.id.account_primary)).check(matches(isEnabled())));
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            var ready = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    android.view.View bottom = activity.findViewById(R.id.bottom_navigation);
                    ready.set(bottom != null && bottom.isShown()
                            && bottom.getWidth() > 0 && bottom.getHeight() > 0);
                });
                return ready.get();
            });
            capture(app, "03-registration-success", () -> onView(withId(R.id.bottom_navigation)).check(matches(isDisplayed())));
            onView(withId(R.id.profileFragment)).perform(click());
            onView(withId(R.id.account_primary)).perform(click());
            onView(withId(R.id.account_avatar)).check(matches(isDisplayed()));
            onView(withId(R.id.account_info)).check(matches(withText(ownEmail)));
            androidx.test.espresso.Espresso.pressBack();
            onView(withId(R.id.settingsFragment)).perform(click());
            onView(withId(R.id.settings_change_password)).perform(click());
            capture(app, "09-password-dialog-empty", () -> onView(withId(android.R.id.button1)).check(matches(not(isEnabled()))));
            onView(withId(R.id.input_password)).perform(replaceText("wrong-password"));
            onView(withId(R.id.input_new_password)).perform(replaceText("123"), closeSoftKeyboard());
            onView(withId(android.R.id.button1)).perform(click());
            capture(app, "09b-password-dialog-too-short", () -> onView(withText(R.string.account_short_password)).check(matches(isDisplayed())));
            onView(withId(R.id.input_new_password)).perform(replaceText(NEW_PASSWORD), closeSoftKeyboard());
            onView(withId(android.R.id.button1)).perform(click());
            String wrongPassword = app.getString(R.string.account_bad_current_password);
            awaitView(scenario, R.id.field_password, v -> wrongPassword.contentEquals(
                    ((com.google.android.material.textfield.TextInputLayout) v).getError() == null ? "" :
                            ((com.google.android.material.textfield.TextInputLayout) v).getError()));
            capture(app, "10-password-wrong-current", () -> onView(withText(R.string.account_bad_current_password)).check(matches(isDisplayed())));
            onView(withId(R.id.input_password)).perform(replaceText(PASSWORD), closeSoftKeyboard());
            onView(withId(android.R.id.button1)).perform(click());
            awaitView(scenario, R.id.account_sign_out, android.view.View::hasWindowFocus);
            capture(app, "11-password-saved", () -> onView(withText(R.string.account_done)).check(matches(isDisplayed())));
            // On older Android, the confirmation can cover the bottom navigation.
            var snackbarGone = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    var snackbar = activity.findViewById(com.google.android.material.R.id.snackbar_text);
                    snackbarGone.set(snackbar == null || !snackbar.isShown());
                });
                return snackbarGone.get();
            });
            onView(withId(R.id.contactsFragment)).perform(click());
            onView(withId(R.id.action_contacts_more)).perform(click());
            onView(withText(R.string.add_contact_title)).inRoot(isPlatformPopup()).perform(click());
            onView(withId(R.id.search_by_name)).perform(click());
            onView(withId(R.id.input_name)).perform(replaceText(peerName.substring(0, peerName.length() - 2)), closeSoftKeyboard());
            onView(withId(R.id.account_primary)).perform(click());
            awaitView(scenario, R.id.account_results, android.view.View::isShown);
            onView(withId(R.id.account_results)).perform(click());
            // Name search deliberately omits phone numbers for privacy.
            String result = peerName;
            capture(app, "12-name-search-results", () -> onView(withText(result)).check(matches(isDisplayed())));
            onView(withText(result)).perform(click());
            capture(app, "13-name-search-preview", () -> onView(withId(R.id.account_info)).check(matches(withText(result))));
            onView(withId(R.id.account_secondary)).perform(click());
            awaitContacts(scenario);
            capture(app, "14-contact-added", () -> onView(withText(peerName)).check(matches(isDisplayed())));
        } finally {
            success(call(accounts::signOut));
        }
    }

    @Test public void accountValidationAndPhoneChangeShowUiFeedback() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            shell("pm grant " + app.getPackageName() + " android.permission.POST_NOTIFICATIONS");
        }
        onMain(() -> accounts = app.container().accounts());
        success(call(accounts::signOut));
        int seed = ThreadLocalRandom.current().nextInt(100_000_000, 990_000_000);
        String ownerPhone = "0" + seed, takenPhone = "0" + (seed + 1), newPhone = "0" + (seed + 2);
        String ownerEmail = email();
        success(this.<User>call(cb -> accounts.register(email(), PASSWORD, "Phone owner", takenPhone, cb)));
        success(call(accounts::signOut));
        success(this.<User>call(cb -> accounts.register(ownerEmail, PASSWORD, "TV2 Account", ownerPhone, cb)));
        success(call(accounts::signOut));
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.account_secondary)).perform(click());
            input(R.id.input_name, "TV2 Validation");
            input(R.id.input_email, "invalid-email");
            input(R.id.input_password, "123");
            input(R.id.input_phone, "1234");
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            captureFieldError(app, scenario, "04a-invalid-email", R.id.field_email, R.string.account_invalid_email);
            captureFieldError(app, scenario, "04b-short-password", R.id.field_password, R.string.account_short_password);
            input(R.id.input_email, ownerEmail);
            input(R.id.input_password, PASSWORD);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            captureFieldError(app, scenario, "04c-invalid-phone", R.id.field_phone, R.string.account_invalid_phone);
            input(R.id.input_phone, newPhone);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            captureFieldError(app, scenario, "04d-email-taken", R.id.field_email, R.string.account_email_taken);
            input(R.id.input_email, email());
            input(R.id.input_phone, takenPhone);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            captureFieldError(app, scenario, "04e-registration-phone-taken", R.id.field_phone, R.string.account_phone_taken);
            onView(withId(R.id.account_secondary)).perform(scrollTo(), click());
            awaitView(scenario, R.id.account_forgot_password, android.view.View::isShown);
            input(R.id.input_email, ownerEmail);
            input(R.id.input_password, "wrong-password");
            onView(withId(R.id.account_primary)).perform(click());
            status(scenario, R.string.account_bad_credentials);
            capture(app, "05-invalid-credentials", () -> onView(withText(R.string.account_bad_credentials)).check(matches(isDisplayed())));
            input(R.id.input_password, PASSWORD);
            onView(withId(R.id.account_primary)).perform(click());
            awaitView(scenario, R.id.bottom_navigation, android.view.View::isShown);
            capture(app, "05b-sign-in-success", () -> onView(withId(R.id.bottom_navigation)).check(matches(isDisplayed())));
            onView(withId(R.id.profileFragment)).perform(click());
            onView(withId(R.id.account_primary)).perform(click());
            input(R.id.input_phone, takenPhone);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            captureFieldError(app, scenario, "15-edit-phone-taken", R.id.field_phone, R.string.account_phone_taken);
            input(R.id.input_name, "TV2 Renamed");
            input(R.id.input_phone, newPhone);
            onView(withId(R.id.account_primary)).perform(scrollTo(), click());
            awaitView(scenario, R.id.profile_phone, v -> v.isShown() && v.getWidth() > 0 && v.getHeight() > 0
                    && newPhone.contentEquals(((android.widget.TextView) v).getText()));
            awaitView(scenario, R.id.profile_name, v -> v.isShown() && v.getWidth() > 0 && v.getHeight() > 0
                    && "TV2 Renamed".contentEquals(((android.widget.TextView) v).getText()));
            capture(app, "16-profile-saved", () -> onView(withId(R.id.profile_name)).check(matches(isDisplayed())));
            var snackbarGoneAfterSave = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    var snackbar = activity.findViewById(com.google.android.material.R.id.snackbar_text);
                    snackbarGoneAfterSave.set(snackbar == null || !snackbar.isShown());
                });
                return snackbarGoneAfterSave.get();
            });
            var profileOpened = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    var host = (androidx.navigation.fragment.NavHostFragment) activity
                            .getSupportFragmentManager().findFragmentById(R.id.nav_host);
                    var destination = host.getNavController().getCurrentDestination();
                    profileOpened.set(destination != null && destination.getId() == R.id.profileFragment);
                });
                return profileOpened.get();
            });
            onView(withId(R.id.settingsFragment)).perform(click());
            var settingsOpened = new java.util.concurrent.atomic.AtomicBoolean();
            var navigationState = new java.util.concurrent.atomic.AtomicReference<String>();
            try {
                await(() -> {
                    scenario.onActivity(activity -> {
                        var host = (androidx.navigation.fragment.NavHostFragment) activity
                                .getSupportFragmentManager().findFragmentById(R.id.nav_host);
                        var destination = host.getNavController().getCurrentDestination();
                        int id = destination == null ? 0 : destination.getId();
                        int selected = ((com.google.android.material.bottomnavigation.BottomNavigationView)
                                activity.findViewById(R.id.bottom_navigation)).getSelectedItemId();
                        navigationState.set("destination=" + id + ", selected=" + selected
                                + ", session=" + accounts.observeSession().getValue());
                        settingsOpened.set(id == R.id.settingsFragment);
                    });
                    return settingsOpened.get();
                });
            } catch (AssertionError timeout) {
                throw new AssertionError("Settings navigation timed out: " + navigationState.get(), timeout);
            }
            awaitView(scenario, R.id.account_sign_out, android.view.View::isShown);
            onView(withId(R.id.account_sign_out)).perform(scrollTo(), click());
            capture(app, "17-sign-out-confirmation", () -> onView(withText(R.string.account_confirm_sign_out)).check(matches(isDisplayed())));
            onView(withId(android.R.id.button1)).perform(click());
            awaitView(scenario, R.id.input_email, android.view.View::isShown);
            capture(app, "18-sign-out-success", () -> onView(withId(R.id.bottom_navigation)).check(matches(not(isDisplayed()))));
        } finally {
            success(call(accounts::signOut));
        }
    }

    @Test public void phoneLookupShowsErrorsAndPreservesCachedContacts() throws Exception {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATORS && !BuildConfig.DEMO_INBOX);
        ChatApplication app = ApplicationProvider.getApplicationContext();
        container = app.container();
        onMain(() -> accounts = container.accounts());
        success(call(accounts::signOut));
        int seed = ThreadLocalRandom.current().nextInt(100_000_000, 990_000_000);
        String peerPhone = "0" + seed, ownPhone = "0" + (seed + 1), missingPhone = "0" + (seed + 2);
        String peerName = "TV2 Contact";
        String otherEmail = email();
        success(this.<User>call(cb -> accounts.register(otherEmail, PASSWORD, peerName, peerPhone, cb)));
        success(call(accounts::signOut));
        success(this.<User>call(cb -> accounts.register(email(), PASSWORD, "TV2 Lookup", ownPhone, cb)));
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            awaitView(scenario, R.id.bottom_navigation, v -> v.isShown() && v.getWidth() > 0 && v.getHeight() > 0);
            var snackbarGone = new java.util.concurrent.atomic.AtomicBoolean();
            await(() -> {
                scenario.onActivity(activity -> {
                    var snackbar = activity.findViewById(com.google.android.material.R.id.snackbar_text);
                    snackbarGone.set(snackbar == null || !snackbar.isShown());
                });
                return snackbarGone.get();
            });
            onView(withId(R.id.contactsFragment)).perform(click());
            awaitView(scenario, R.id.action_contacts_more, android.view.View::isShown);
            onView(withId(R.id.action_contacts_more)).perform(click());
            onView(withText(R.string.add_contact_title)).inRoot(isPlatformPopup()).perform(click());
            lookup("1234");
            captureFieldError(app, scenario, "19-search-invalid-phone", R.id.field_phone, R.string.account_invalid_phone);
            lookup(missingPhone);
            captureStatus(app, scenario, "20-search-phone-not-found", R.string.account_not_found);
            lookup(ownPhone);
            captureStatus(app, scenario, "21-search-self-contact", R.string.account_self_contact);
            onView(withId(R.id.search_by_name)).perform(click());
            input(R.id.input_name, UUID.randomUUID().toString());
            onView(withId(R.id.account_primary)).perform(click());
            captureStatus(app, scenario, "22-search-name-not-found", R.string.account_name_not_found);
            onView(withId(R.id.search_by_name)).perform(click());
            lookup("+84 " + peerPhone.substring(1));
            awaitView(scenario, R.id.account_secondary, android.view.View::isShown);
            capture(app, "23-search-by-phone-preview", () -> onView(withId(R.id.account_info)).check(matches(isDisplayed())));
            onView(withId(R.id.account_secondary)).perform(click());
            awaitContacts(scenario);
            await(() -> !container.database().contacts().list().isEmpty());
            onView(withText(peerName)).perform(click());
            awaitView(scenario, R.id.text_profile_name, view -> view.isShown()
                    && peerName.contentEquals(((android.widget.TextView) view).getText()));
            capture(app, "tv3-peer-profile", () -> onView(withId(R.id.text_profile_name)).check(matches(withText(peerName))));
            androidx.test.espresso.Espresso.pressBack();
            awaitContacts(scenario);
            onView(withId(R.id.action_contacts_more)).perform(click());
            onView(withText(R.string.add_contact_title)).inRoot(isPlatformPopup()).perform(click());
            lookup(peerPhone);
            awaitView(scenario, R.id.account_secondary, android.view.View::isShown);
            onView(withId(R.id.account_secondary)).perform(click());
            captureStatus(app, scenario, "24-contact-already-added", R.string.account_contact_exists);
            Tasks.await(container.firestore().disableNetwork(), 10, TimeUnit.SECONDS);
            lookup(missingPhone);
            captureStatus(app, scenario, "25-contact-lookup-offline", R.string.account_network);
            androidx.test.espresso.Espresso.pressBack();
            awaitContacts(scenario);
            capture(app, "26-contacts-cached-offline", () -> onView(withText(peerName)).check(matches(isDisplayed())));
            Tasks.await(container.firestore().enableNetwork(), 10, TimeUnit.SECONDS);
            onView(withId(R.id.settingsFragment)).perform(click());
            awaitView(scenario, R.id.account_sign_out, android.view.View::isShown);
            onView(withId(R.id.account_sign_out)).perform(scrollTo(), click());
            onView(withId(android.R.id.button1)).perform(click());
            awaitView(scenario, R.id.input_email, android.view.View::isShown);
            input(R.id.input_email, otherEmail);
            input(R.id.input_password, PASSWORD);
            onView(withId(R.id.account_primary)).perform(click());
            awaitView(scenario, R.id.bottom_navigation, android.view.View::isShown);
            onView(withId(R.id.contactsFragment)).perform(click());
            awaitView(scenario, R.id.text_empty, android.view.View::isShown);
            capture(app, "27-another-account-empty-contacts", () -> onView(withId(R.id.text_empty)).check(matches(isDisplayed())));
        } finally {
            Tasks.await(container.firestore().enableNetwork(), 10, TimeUnit.SECONDS);
            success(call(accounts::signOut));
        }
    }

    private static void awaitContacts(ActivityScenario<MainActivity> scenario) throws InterruptedException {
        awaitView(scenario, R.id.recycler_contacts, view -> {
            var list = (androidx.recyclerview.widget.RecyclerView) view;
            return list.isShown() && list.hasWindowFocus() && list.getChildCount() == 1
                    && !list.hasPendingAdapterUpdates() && !list.isAnimating();
        });
    }

    private static void input(int id, String value) {
        onView(withId(id)).perform(scrollTo(), replaceText(value), closeSoftKeyboard());
    }

    private static void lookup(String phone) {
        input(R.id.input_phone, phone);
        onView(withId(R.id.account_primary)).perform(scrollTo(), click());
    }

    private static void captureStatus(ChatApplication app, ActivityScenario<MainActivity> scenario,
            String name, int message) throws Exception {
        status(scenario, message);
        capture(app, name, () -> onView(withText(message)).check(matches(isDisplayed())));
    }

    private static void captureFieldError(ChatApplication app, ActivityScenario<MainActivity> scenario,
            String name, int id, int message) throws Exception {
        awaitView(scenario, id, view -> {
            var field = (com.google.android.material.textfield.TextInputLayout) view;
            return view.isShown() && field.getError() != null
                    && view.getContext().getString(message).contentEquals(field.getError());
        });
        capture(app, name, () -> onView(withText(message)).check(matches(isDisplayed())));
    }

    private static void status(ActivityScenario<MainActivity> scenario, int text) throws InterruptedException {
        awaitView(scenario, R.id.account_status, v -> v.isShown() &&
                v.getContext().getString(text).contentEquals(((android.widget.TextView) v).getText()));
    }

    private static void awaitView(ActivityScenario<MainActivity> scenario, int id,
            java.util.function.Predicate<android.view.View> condition) throws InterruptedException {
        awaitView(scenario, id, condition, 15);
    }

    private static void awaitView(ActivityScenario<MainActivity> scenario, int id,
            java.util.function.Predicate<android.view.View> condition, long timeoutSeconds) throws InterruptedException {
        var ready = new java.util.concurrent.atomic.AtomicBoolean();
        await(() -> {
            scenario.onActivity(activity -> {
                var view = activity.findViewById(id);
                // Dialog content is not part of the activity view hierarchy.
                if (id == R.id.field_password && (view == null || !view.isShown())) {
                    view = null;
                    var host = activity.getSupportFragmentManager().findFragmentById(R.id.nav_host);
                    var screen = host.getChildFragmentManager().getPrimaryNavigationFragment();
                    var dialog = (androidx.fragment.app.DialogFragment) screen.getChildFragmentManager()
                            .findFragmentByTag("change-password");
                    if (dialog != null && dialog.getDialog() != null) view = dialog.getDialog().findViewById(id);
                }
                ready.set(view != null && condition.test(view));
            });
            return ready.get();
        }, timeoutSeconds);
    }

    private static void await(Supplier<Boolean> condition) throws InterruptedException {
        await(condition, 15);
    }

    private static void await(Supplier<Boolean> condition, long timeoutSeconds) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        while (System.nanoTime() < end) {
            if (condition.get()) return;
            Thread.sleep(100);
        }
        fail("Condition did not become true");
    }
    private static void onMain(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }
    private <T> ApiResult<T> call(Consumer<ResultCallback<T>> command) throws InterruptedException {
        var queue = new ArrayBlockingQueue<ApiResult<T>>(1);
        onMain(() -> command.accept(queue::offer));
        ApiResult<T> result = queue.poll(30, TimeUnit.SECONDS);
        assertNotNull("Timed out waiting for repository callback", result);
        return result;
    }
    private static <T> T success(ApiResult<T> result) {
        assertTrue("Expected success: " + result, result instanceof ApiResult.Success<?>);
        return ((ApiResult.Success<T>) result).value();
    }
    private static void assertCode(String code, ApiResult<?> result) {
        assertTrue("Expected failure: " + result, result instanceof ApiResult.Failure<?>);
        assertEquals(code, ((ApiResult.Failure<?>) result).code());
    }
    private static String email() { return "tv2-" + UUID.randomUUID() + "@example.test"; }
}
