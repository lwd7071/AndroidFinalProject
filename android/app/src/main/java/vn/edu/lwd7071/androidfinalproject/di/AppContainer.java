package vn.edu.lwd7071.androidfinalproject.di;

import android.content.Context;

import androidx.room.Room;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.MemoryCacheSettings;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.core.AppExecutors;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.InboxDemoData;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote;
import vn.edu.lwd7071.androidfinalproject.data.remote.HttpMessageApi;
import vn.edu.lwd7071.androidfinalproject.data.repository.AuthRepository.SessionState;
import vn.edu.lwd7071.androidfinalproject.data.repository.CachedInboxRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.CachedUserRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;
import vn.edu.lwd7071.androidfinalproject.data.repository.InboxRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.UserRepository;

public final class AppContainer {
    private static final String EMULATOR_HOST = "10.0.2.2";
    private final Context context;
    private final ChatDatabase database;
    private final AppExecutors executors = new AppExecutors();
    private FirebaseAuth auth;
    private FirebaseFirestore firestore;
    private final UserRepository userRepository;
    private FirebaseAccounts accounts;
    private final CachedInboxRepository inboxRepository;
    private ChatRepository chat;

    public AppContainer(Context context) {
        this.context = context.getApplicationContext();
        database = BuildConfig.DEMO_INBOX
                ? Room.inMemoryDatabaseBuilder(this.context, ChatDatabase.class).build()
                : Room.databaseBuilder(this.context, ChatDatabase.class, "chat.db")
                        .addMigrations(ChatDatabase.MIGRATION_1_2, ChatDatabase.MIGRATION_2_3,
                                ChatDatabase.MIGRATION_3_4).build();
        if (BuildConfig.DEMO_INBOX) executors.diskIO().execute(() -> InboxDemoData.seed(database));
        userRepository = new CachedUserRepository(database);
        inboxRepository = new CachedInboxRepository(database.conversations());
    }

    public InboxRepository inboxRepository() {
        return inboxRepository;
    }

    public ChatDatabase database() {
        return database;
    }

    public UserRepository userRepository() {
        return BuildConfig.DEMO_INBOX ? userRepository : accounts();
    }

    public FirebaseAccounts accounts() {
        if (accounts == null) {
            accounts = new FirebaseAccounts(
                    context, auth(), firestore(), database, executors.diskIO(), executors.mainThread());
            var repository = chat();
            if (repository != null) {
                accounts.observeSession().observeForever(state -> {
                    repository.setSession(state == SessionState.READY ? auth().getCurrentUser() : null);
                    if (state == SessionState.READY && !BuildConfig.USE_FIREBASE_EMULATORS) {
                        com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken()
                                .addOnSuccessListener(this::registerPushToken);
                    }
                });
            }
        }
        return accounts;
    }

    public synchronized ChatRepository chat() {
        if (BuildConfig.DEMO_INBOX || !isFirebaseConfigured()) return null;
        if (chat == null) {
            chat = new ChatRepository(context, auth(), new ChatRemote(firestore()), database,
                    executors, new HttpMessageApi(BuildConfig.MESSAGE_API_BASE_URL, BuildConfig.PHASE2_LOCAL_API));
            inboxRepository.setChat(chat);
        }
        return chat;
    }

    public void registerPushToken(String token) {
        if (BuildConfig.DEMO_INBOX || BuildConfig.USE_FIREBASE_EMULATORS || !isFirebaseConfigured()) return;
        if (accounts().observeSession().getValue() != SessionState.READY) return;
        var user = auth().getCurrentUser();
        if (user != null) {
            var fields = new java.util.HashMap<String, Object>();
            fields.put("fcmToken", token);
            fields.put("updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
            vn.edu.lwd7071.androidfinalproject.data.remote.PushDevice.reference(context, firestore(), user.getUid())
                    .set(fields);
        }
    }

    public void startConfiguredSession() {
        if (!BuildConfig.DEMO_INBOX && isFirebaseConfigured()) accounts();
    }

    public AppExecutors executors() {
        return executors;
    }

    public boolean isFirebaseConfigured() {
        return BuildConfig.USE_FIREBASE_EMULATORS || FirebaseOptions.fromResource(context) != null;
    }

    public synchronized FirebaseAuth auth() {
        initializeFirebase();
        return auth;
    }

    public synchronized FirebaseFirestore firestore() {
        initializeFirebase();
        return firestore;
    }

    private void initializeFirebase() {
        if (auth != null) {
            return;
        }
        FirebaseApp app;
        if (BuildConfig.USE_FIREBASE_EMULATORS) {
            FirebaseOptions options = new FirebaseOptions.Builder()
                    .setProjectId("demo-android-final-project")
                    .setApplicationId("1:1234567890:android:1234567890abcdef")
                    .setApiKey("demo-emulator-only").build();
            app = FirebaseApp.initializeApp(context, options, "local-emulators");
        } else {
            app = FirebaseApp.initializeApp(context);
            if (app == null) {
                throw new IllegalStateException("Add app/google-services.json or enable the Firebase emulators.");
            }
        }
        FirebaseAuth configuredAuth = FirebaseAuth.getInstance(app);
        FirebaseFirestore configuredFirestore = FirebaseFirestore.getInstance(app);
        if (BuildConfig.USE_FIREBASE_EMULATORS) {
            configuredAuth.useEmulator(EMULATOR_HOST, 9099);
            configuredFirestore.useEmulator(EMULATOR_HOST, 8080);
        }
        // Room is the durable offline store and is cleared at the session boundary.
        configuredFirestore.setFirestoreSettings(new FirebaseFirestoreSettings.Builder(
                configuredFirestore.getFirestoreSettings())
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build());
        firestore = configuredFirestore;
        auth = configuredAuth;
    }
}
