package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.Source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.Validators;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ContactEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;
import vn.edu.lwd7071.androidfinalproject.data.remote.FirebasePasswordLink;
import vn.edu.lwd7071.androidfinalproject.model.Contact;
import vn.edu.lwd7071.androidfinalproject.model.User;

import vn.edu.lwd7071.androidfinalproject.data.remote.UsernameApi;

/** All public calls and Firebase callbacks run on main. */
public final class FirebaseAccounts implements AuthRepository, UserRepository {
    private final Context context;
    private final FirebaseAuth auth;
    private final FirebaseFirestore firestore;
    private final ChatDatabase db;
    private final Executor disk;
    private final Executor main;
    private final Executor network;
    private final SharedPreferences prefs;
    private final CachedUserRepository cache;
    private final UsernameApi usernames;
    private final MutableLiveData<SessionState> session = new MutableLiveData<>(SessionState.CHECKING_PROFILE);
    private ListenerRegistration profileListener;
    private ListenerRegistration contactsListener;
    private volatile int epoch;
    private volatile int contactsRevision;
    private boolean authBusy;
    private boolean cleaning;
    private boolean initialized;
    private String activeUid;
    private RegistrationDraft registrationDraft;
    private final MutableLiveData<Boolean> registrationEmailSent = new MutableLiveData<>();
    private java.util.function.BiConsumer<String, ResultCallback<List<User>>> nameSearchDelegate;

    public void setNameSearchDelegate(java.util.function.BiConsumer<String, ResultCallback<List<User>>> delegate) {
        this.nameSearchDelegate = delegate;
    }

    public record RegistrationDraft(String uid, String name, String phone) {}

    public FirebaseAccounts(Context context, FirebaseAuth auth, FirebaseFirestore firestore,
            ChatDatabase db, Executor disk, Executor main, Executor network, UsernameApi usernames) {
        this.context = context.getApplicationContext();
        this.auth = auth;
        this.firestore = firestore;
        this.db = db;
        this.disk = disk;
        this.main = main;
        this.network = network;
        this.usernames = usernames;
        prefs = context.getSharedPreferences("room_session", Context.MODE_PRIVATE);
        cache = new CachedUserRepository(db);
        auth.addAuthStateListener(ignored -> {
            if (!authBusy && !cleaning && (!initialized || !Objects.equals(activeUid, uid()))) {
                openSession(null);
            }
        });
    }

    private String uid() {
        FirebaseUser current = auth.getCurrentUser();
        return current == null ? null : current.getUid();
    }

    private DocumentReference profile(String uid) { return firestore.collection("users").document(uid); }
    private DocumentReference index(String phone) { return firestore.collection("phone_index").document(phone); }
    private static final class AccountError extends RuntimeException {
        AccountError(String code) { super(code); }
    }
    private static <T> void fail(ResultCallback<T> cb, String code) {
        if (cb != null) cb.onResult(new ApiResult.Failure<>(code, code));
    }
    private static <T> void ok(ResultCallback<T> cb, T value) {
        if (cb != null) cb.onResult(new ApiResult.Success<>(value));
    }
    private static AccountError accountError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof AccountError known) return known;
        }
        return null;
    }
    private <T> void failure(ResultCallback<T> cb, Exception error) {
        AccountError known = accountError(error);
        if (known != null) fail(cb, known.getMessage());
        else if (error instanceof UsernameApi.Failure apiError) fail(cb, apiError.getMessage());
        else if (error instanceof FirebasePasswordLink.Failure linkError) fail(cb, linkError.getMessage());
        else if (error instanceof FirebaseAuthException e) {
            String code = e.getErrorCode();
            if (uid() != null && !cleaning && ("ERROR_USER_DISABLED".equals(code)
                    || "ERROR_USER_TOKEN_EXPIRED".equals(code) || "ERROR_INVALID_USER_TOKEN".equals(code))) {
                signOut(null);
            }
            fail(cb, code);
        }
        else if (error instanceof FirebaseFirestoreException e) {
            if (e.getCode() == FirebaseFirestoreException.Code.UNAUTHENTICATED && uid() != null && !cleaning) {
                signOut(null);
            }
            fail(cb, e.getCode().name());
        } else fail(cb, "INTERNAL");
    }
    private boolean current(int ticket, String owner) {
        return ticket == epoch && Objects.equals(owner, uid());
    }
    private void detach() {
        if (profileListener != null) profileListener.remove();
        if (contactsListener != null) contactsListener.remove();
        profileListener = null;
        contactsListener = null;
    }
    @SuppressLint("ApplySharedPref") // Keep the persisted cache owner in step with the Room clear.
    private void openSession(ResultCallback<User> cb) {
        initialized = true;
        String owner = uid();
        activeUid = owner;
        int ticket = ++epoch;
        detach();
        session.setValue(SessionState.CHECKING_PROFILE);
        disk.execute(() -> {
            if (!current(ticket, owner)) return;
            if (owner == null || !owner.equals(prefs.getString("uid", null))) {
                db.clearAllTables();
                prefs.edit().putString("uid", owner).commit();
            }
            UserEntity saved = owner == null ? null : db.users().find(owner);
            main.execute(() -> {
                if (!current(ticket, owner)) return;
                if (owner == null) { session.setValue(SessionState.SIGNED_OUT); return; }
                if (saved != null) ready(owner);
                profileListener = profile(owner).addSnapshotListener(MetadataChanges.INCLUDE, (doc, error) -> {
                    if (!current(ticket, owner) || authBusy) return;
                    if (error != null) { failure(cb, error); return; }
                    if (doc == null || doc.getMetadata().isFromCache() || doc.getMetadata().hasPendingWrites()) return;
                    if (!doc.exists()) {
                        if (contactsListener != null) contactsListener.remove();
                        contactsListener = null;
                        contactsRevision++;
                        session.setValue(SessionState.NEEDS_PROFILE);
                        fail(cb, "PROFILE_REQUIRED");
                        return;
                    }
                    User user = read(doc, auth.getCurrentUser().getEmail());
                    saveUser(ticket, owner, user, () -> { ready(owner); ok(cb, user); });
                });
            });
        });
    }

    private void ready(String owner) {
        if (contactsListener == null) {
            int ticket = epoch;
            contactsListener = profile(owner).collection("contacts")
                    .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                if (!current(ticket, owner)) return;
                if (error != null) { failure(null, error); return; }
                if (snapshot == null || snapshot.getMetadata().isFromCache()
                        || snapshot.getMetadata().hasPendingWrites()) return;
                int revision = ++contactsRevision;
                List<Task<DocumentSnapshot>> profiles = new ArrayList<>();
                var addedAt = new HashMap<String, com.google.firebase.Timestamp>();
                for (DocumentSnapshot contact : snapshot) {
                    addedAt.put(contact.getId(), contact.getTimestamp("addedAt"));
                    profiles.add(profile(contact.getId()).get(Source.SERVER));
                }
                Tasks.<DocumentSnapshot>whenAllSuccess(profiles).addOnSuccessListener(users -> disk.execute(() -> {
                    if (!current(ticket, owner) || revision != contactsRevision) return;
                    db.runInTransaction(() -> {
                        db.contacts().clear();
                        for (DocumentSnapshot doc : users) {
                            if (!doc.exists()) continue;
                            db.users().upsert(entity(read(doc, null)));
                            var timestamp = addedAt.get(doc.getId());
                            db.contacts().upsert(new ContactEntity(doc.getId(), millis(timestamp)));
                        }
                    });
                })).addOnFailureListener(e -> { if (current(ticket, owner)) failure(null, e); });
            });
        }
        registrationDraft = null;
        if (session.getValue() != SessionState.READY) session.setValue(SessionState.READY);
    }

    private static long millis(com.google.firebase.Timestamp timestamp) {
        return timestamp == null ? 0 : timestamp.toDate().getTime();
    }
    private static User read(DocumentSnapshot doc, String email) {
        return new User(doc.getId(), email, Objects.requireNonNull(doc.getString("phone")),
                Objects.requireNonNull(doc.getString("displayName")), doc.getString("avatarUrl"),
                millis(doc.getTimestamp("updatedAt")));
    }
    private static UserEntity entity(User u) {
        return new UserEntity(u.uid(), u.email(), u.phone(), u.displayName(), u.avatarUrl(), u.updatedAt());
    }
    private void saveUser(int ticket, String owner, User user, Runnable done) {
        disk.execute(() -> {
            if (!current(ticket, owner)) return;
            db.users().upsert(entity(user));
            main.execute(() -> { if (current(ticket, owner)) done.run(); });
        });
    }
    private static <T> ResultCallback<T> once(ResultCallback<T> cb) {
        return new ResultCallback<>() {
            private boolean sent;
            @Override public void onResult(ApiResult<T> result) {
                if (!sent) { sent = true; if (cb != null) cb.onResult(result); }
            }
        };
    }
    @Override public LiveData<SessionState> observeSession() { return session; }

    @Override public void signIn(String email, String password, ResultCallback<User> cb) {
        if (!Validators.isValidEmail(email)) { fail(cb, "INVALID_EMAIL"); return; }
        if (password == null || password.isEmpty()) { fail(cb, "INVALID_PASSWORD"); return; }
        authenticate(() -> auth.signInWithEmailAndPassword(email.trim(), password), cb);
    }

    public void requestPasswordReset(String email, ResultCallback<Void> cb) {
        if (!Validators.isValidEmail(email)) { fail(cb, "INVALID_EMAIL"); return; }
        useEmailLanguage();
        auth.sendPasswordResetEmail(email.trim()).addOnCompleteListener(result -> {
            Exception error = result.getException();
            if (result.isSuccessful() || (error instanceof FirebaseAuthException authError
                    && ("ERROR_USER_NOT_FOUND".equals(authError.getErrorCode())
                    || "ERROR_USER_DISABLED".equals(authError.getErrorCode())))) {
                ok(cb, null);
            } else emailFailure(cb, error);
        });
    }

    public boolean isEmailVerified() {
        FirebaseUser user = auth.getCurrentUser();
        return user != null && user.isEmailVerified();
    }

    public void refreshEmailVerification(ResultCallback<Void> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) { fail(cb, "UNAUTHENTICATED"); return; }
        user.reload().addOnCompleteListener(result -> {
            if (result.isSuccessful()) ok(cb, null); else emailFailure(cb, result.getException());
        });
    }

    public void resendEmailVerification(ResultCallback<Boolean> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || !canChangePassword()) { fail(cb, "UNAUTHENTICATED"); return; }
        int ticket = epoch;
        user.reload().onSuccessTask(ignored -> {
            if (!current(ticket, user.getUid())) return Tasks.forException(new AccountError("UNAUTHENTICATED"));
            if (isEmailVerified()) return Tasks.forResult(false);
            return sendVerificationEmail(user).onSuccessTask(sent -> Tasks.forResult(true));
        }).addOnCompleteListener(result -> {
            if (result.isSuccessful()) ok(cb, result.getResult()); else emailFailure(cb, result.getException());
        });
    }

    public LiveData<Boolean> observeRegistrationEmailSent() {
        return registrationEmailSent;
    }

    public void clearRegistrationEmailNotice() {
        registrationEmailSent.setValue(null);
    }

    private void useEmailLanguage() {
        var locales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales();
        Locale locale = locales.isEmpty() ? context.getResources().getConfiguration().getLocales().get(0) : locales.get(0);
        auth.setLanguageCode(locale.getLanguage());
    }

    private Task<Void> sendVerificationEmail(FirebaseUser user) {
        useEmailLanguage();
        return user.sendEmailVerification();
    }

    private <T> void emailFailure(ResultCallback<T> cb, Exception error) {
        if (error instanceof FirebaseNetworkException) fail(cb, "ERROR_NETWORK_REQUEST_FAILED");
        else if (error instanceof FirebaseTooManyRequestsException) fail(cb, "ERROR_TOO_MANY_REQUESTS");
        else failure(cb, error);
    }

    public void signInWithGoogle(String idToken, ResultCallback<User> cb) {
        if (idToken == null || idToken.trim().isEmpty()) { fail(cb, "GOOGLE_SIGN_IN_FAILED"); return; }
        authenticate(() -> auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)), cb);
    }

    public boolean canChangePassword() {
        FirebaseUser user = auth.getCurrentUser();
        return user != null && user.getProviderData().stream()
                .anyMatch(provider -> EmailAuthProvider.PROVIDER_ID.equals(provider.getProviderId()));
    }

    public boolean supportsUsernameSignIn() { return usernames.configured(); }

    public boolean canCreateConvoPassword() {
        FirebaseUser user = auth.getCurrentUser();
        return user != null && Validators.isValidEmail(user.getEmail()) && user.isEmailVerified()
                && !canChangePassword() && user.getProviderData().stream()
                .anyMatch(provider -> GoogleAuthProvider.PROVIDER_ID.equals(provider.getProviderId()));
    }

    public void createConvoPassword(String owner, String googleIdToken, String password, ResultCallback<Void> cb) {
        FirebaseUser user = auth.getCurrentUser();
        int ticket = epoch;
        if (user == null || !current(ticket, owner) || !canCreateConvoPassword()) {
            fail(cb, "UNAUTHENTICATED");
            return;
        }
        if (!Validators.isValidPassword(password)) { fail(cb, "INVALID_PASSWORD"); return; }
        String email = user.getEmail();
        user.reauthenticate(GoogleAuthProvider.getCredential(googleIdToken, null))
                .onSuccessTask(ignored -> {
                    if (!current(ticket, owner) || !canCreateConvoPassword() || !email.equals(user.getEmail())) {
                        return Tasks.forException(new AccountError("UNAUTHENTICATED"));
                    }
                    return user.getIdToken(false);
                }).onSuccessTask(token -> {
                    if (!current(ticket, owner) || !canCreateConvoPassword() || !email.equals(user.getEmail())) {
                        return Tasks.forException(new AccountError("UNAUTHENTICATED"));
                    }
                    // Firebase supports linking email/password via signUp with an ID token
                    // even when email enumeration protection is enabled.
                    return FirebasePasswordLink.link(network, auth.getApp().getOptions().getApiKey(),
                            token.getToken(), owner, email, password);
                }).continueWithTask(linked -> {
                    if (linked.isSuccessful()) return Tasks.forResult(null);
                    Exception error = Objects.requireNonNull(linked.getException());
                    if (error instanceof FirebasePasswordLink.Failure
                            && "ERROR_EMAIL_ALREADY_IN_USE".equals(error.getMessage())
                            && current(ticket, owner) && canCreateConvoPassword() && email.equals(user.getEmail())) {
                        return user.linkWithCredential(EmailAuthProvider.getCredential(email, password))
                                .onSuccessTask(ignored -> Tasks.forResult(null));
                    }
                    return Tasks.forException(error);
                }).onSuccessTask(ignored -> {
                    if (!current(ticket, owner)) return Tasks.forException(new AccountError("UNAUTHENTICATED"));
                    return user.reauthenticate(EmailAuthProvider.getCredential(email, password));
                }).onSuccessTask(ignored -> {
                    if (!current(ticket, owner)) return Tasks.forException(new AccountError("UNAUTHENTICATED"));
                    return user.reload();
                }).addOnCompleteListener(result -> {
                    if (!current(ticket, owner)) fail(cb, "UNAUTHENTICATED");
                    else if (result.isSuccessful() && canChangePassword()) ok(cb, null);
                    else if (result.getException() instanceof FirebaseNetworkException) {
                        fail(cb, "ERROR_NETWORK_REQUEST_FAILED");
                    } else failure(cb, result.getException());
                });
    }

    public void signInWithUsername(String username, String password, ResultCallback<User> cb) {
        if (!Validators.isValidUsername(username)) { fail(cb, "INVALID_USERNAME"); return; }
        if (password == null || password.isEmpty()) { fail(cb, "ERROR_INVALID_CREDENTIAL"); return; }
        authenticate(() -> usernames.signIn(username.trim(), password).onSuccessTask(token ->
                token.isEmpty() ? Tasks.forException(new AccountError("ERROR_INVALID_CREDENTIAL"))
                        : auth.signInWithCustomToken(token)), cb);
    }

    public void readUsername(ResultCallback<String> cb) { manageUsername(null, cb); }

    public void saveUsername(String username, ResultCallback<String> cb) {
        if (!Validators.isValidUsername(username)) { fail(cb, "INVALID_USERNAME"); return; }
        manageUsername(username.trim(), cb);
    }

    private void manageUsername(String username, ResultCallback<String> cb) {
        var user = auth.getCurrentUser();
        if (user == null || !canChangePassword()) { fail(cb, "UNAUTHENTICATED"); return; }
        int ticket = epoch;
        user.getIdToken(false).onSuccessTask(result -> {
            if (!current(ticket, user.getUid())) return Tasks.forException(new AccountError("UNAUTHENTICATED"));
            return username == null ? usernames.read(result.getToken()) : usernames.save(result.getToken(), username);
        }).addOnCompleteListener(result -> {
            if (!current(ticket, user.getUid())) fail(cb, "UNAUTHENTICATED");
            else if (result.isSuccessful()) ok(cb, result.getResult());
            else failure(cb, result.getException());
        });
    }

    private void authenticate(Supplier<Task<AuthResult>> operation, ResultCallback<User> cb) {
        if (authBusy || cleaning || uid() != null) { fail(cb, "BUSY"); return; }
        authBusy = true;
        operation.get().addOnCompleteListener(result -> {
            authBusy = false;
            if (!result.isSuccessful()) { failure(cb, result.getException()); return; }
            openSession(once(cb));
        });
    }

    @Override public void register(String email, String password, String name, String phone, ResultCallback<User> cb) {
        String normalized = Validators.normalizePhone(phone);
        if (!Validators.isValidEmail(email)) { fail(cb, "INVALID_EMAIL"); return; }
        if (!Validators.isValidPassword(password)) { fail(cb, "INVALID_PASSWORD"); return; }
        if (!validName(name)) { fail(cb, "INVALID_NAME"); return; }
        if (normalized == null) { fail(cb, "INVALID_PHONE"); return; }
        if (authBusy || cleaning || uid() != null) { fail(cb, "BUSY"); return; }
        authBusy = true;
        auth.createUserWithEmailAndPassword(email.trim(), password).addOnCompleteListener(created -> {
            if (!created.isSuccessful()) { authBusy = false; failure(cb, created.getException()); return; }
            FirebaseUser user = created.getResult().getUser();
            registrationDraft = new RegistrationDraft(user.getUid(), name.trim(), normalized);
            createProfile(user.getUid(), name.trim(), normalized).addOnCompleteListener(result -> {
                if (result.isSuccessful()) { finishRegistration(user, cb); return; }
                Exception error = result.getException();
                // Only roll back a definitive conflict, never an uncertain commit after network loss.
                AccountError known = accountError(error);
                if (known != null && "PHONE_ALREADY_EXISTS".equals(known.getMessage())) {
                    user.delete().addOnCompleteListener(deleted -> {
                        registrationDraft = null;
                        auth.signOut();
                        authBusy = false;
                        // The newly created UID never opened a Room session. Keep Register mounted
                        // so the conflict appears on its field and the user can correct the draft.
                        if (session.getValue() != SessionState.SIGNED_OUT) openSession(null);
                        fail(cb, deleted.isSuccessful() ? "PHONE_ALREADY_EXISTS" : "ROLLBACK_INCOMPLETE");
                    });
                } else {
                    authBusy = false;
                    openSession(null);
                    failure(cb, error);
                }
            });
        });
    }

    private void finishRegistration(FirebaseUser user, ResultCallback<User> cb) {
        authBusy = false;
        openSession(once(cb));
        int ticket = epoch;
        sendVerificationEmail(user).addOnCompleteListener(result -> {
            if (current(ticket, user.getUid())) registrationEmailSent.setValue(result.isSuccessful());
        });
    }

    private Task<Void> createProfile(String owner, String name, String phone) {
        // Unlike a transaction, a server-only read rejects promptly if Firestore is offline.
        // Re-read inside the transaction; the preflight does not authorize any writes.
        var user = profile(owner);
        return user.get(Source.SERVER).onSuccessTask(ignored -> firestore.runTransaction(tx -> {
            var phoneIndex = index(phone);
            if (tx.get(user).exists()) return null;
            var entry = tx.get(phoneIndex);
            if (entry.exists() && !owner.equals(entry.getString("uid"))) throw new AccountError("PHONE_ALREADY_EXISTS");
            Object now = FieldValue.serverTimestamp();
            if (!entry.exists()) tx.set(phoneIndex, phoneIndexData(owner, phone, now));
            Map<String, Object> data = profileFields(name, phone, now);
            data.put("uid", owner);
            data.put("createdAt", now);
            tx.set(user, data);
            return null;
        }));
    }
    private static Map<String, Object> phoneIndexData(String owner, String phone, Object now) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", owner);
        data.put("phone", phone);
        data.put("createdAt", now);
        return data;
    }

    private static Map<String, Object> profileFields(String name, String phone, Object now) {
        Map<String, Object> data = new HashMap<>();
        data.put("displayName", name);
        data.put("displayNameLower", name.toLowerCase(Locale.ROOT));
        data.put("phone", phone);
        data.put("updatedAt", now);
        return data;
    }

    private static boolean validName(String name) { return name != null && !name.trim().isEmpty(); }

    @Override public void completeProfile(String name, String phone, ResultCallback<User> cb) {
        String owner = uid(), normalized = Validators.normalizePhone(phone);
        if (owner == null) { fail(cb, "UNAUTHENTICATED"); return; }
        if (session.getValue() != SessionState.NEEDS_PROFILE || authBusy) { fail(cb, "BUSY"); return; }
        if (!validName(name)) { fail(cb, "INVALID_NAME"); return; }
        if (normalized == null) { fail(cb, "INVALID_PHONE"); return; }
        authBusy = true;
        int ticket = epoch;
        createProfile(owner, name.trim(), normalized).addOnCompleteListener(result -> {
            if (current(ticket, owner) && result.isSuccessful() && canChangePassword() && !isEmailVerified()) {
                finishRegistration(auth.getCurrentUser(), cb);
                return;
            }
            authBusy = false;
            if (!current(ticket, owner)) return;
            if (result.isSuccessful()) openSession(once(cb)); else failure(cb, result.getException());
        });
    }

    @Override public void changePassword(String current, String next, ResultCallback<Void> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || user.getEmail() == null) { fail(cb, "UNAUTHENTICATED"); return; }
        if (current == null || current.isEmpty()) { fail(cb, "INVALID_CURRENT_PASSWORD"); return; }
        if (!Validators.isValidPassword(next)) { fail(cb, "INVALID_PASSWORD"); return; }
        int ticket = epoch;
        user.reauthenticate(EmailAuthProvider.getCredential(user.getEmail(), current))
                .continueWithTask(reauth -> {
                    if (reauth.isSuccessful()) return user.updatePassword(next);
                    Exception error = reauth.getException();
                    return Tasks.forException(error instanceof FirebaseAuthInvalidCredentialsException
                            ? new AccountError("WRONG_CURRENT_PASSWORD") : Objects.requireNonNull(error));
                }).addOnCompleteListener(result -> {
                    if (!current(ticket, user.getUid())) return;
                    if (result.isSuccessful()) ok(cb, null); else failure(cb, result.getException());
                });
    }

    @SuppressLint("ApplySharedPref") // Persist cache cleanup before exposing SIGNED_OUT.
    @Override public void signOut(ResultCallback<Void> cb) {
        if (authBusy || cleaning) { fail(cb, "BUSY"); return; }
        cleaning = true;
        registrationDraft = null;
        clearRegistrationEmailNotice();
        ++epoch;
        detach();
        session.setValue(SessionState.CHECKING_PROFILE);
        // The chat session observer cancels its WorkManager queue before Room is cleared.
        String owner = uid();
        var unregister = owner == null || vn.edu.lwd7071.androidfinalproject.BuildConfig.USE_FIREBASE_EMULATORS
                ? null : vn.edu.lwd7071.androidfinalproject.data.remote.PushDevice.reference(context, firestore, owner).delete();
        disk.execute(() -> {
            if (unregister != null) {
                try { Tasks.await(unregister, 2, java.util.concurrent.TimeUnit.SECONDS); }
                catch (InterruptedException cancelled) { Thread.currentThread().interrupt(); }
                catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException unavailable) { }
            }
            db.clearAllTables();
            if (owner != null) vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile.clear(context, owner);
            prefs.edit().remove("uid").commit();
            main.execute(() -> {
                auth.signOut();
                activeUid = null;
                initialized = true;
                cleaning = false;
                session.setValue(SessionState.SIGNED_OUT);
                ok(cb, null);
            });
        });
    }

    @Override public LiveData<User> observeUser(String uid) {
        return new androidx.lifecycle.MediatorLiveData<>() {
            private ListenerRegistration remote;
            { addSource(cache.observeUser(uid), this::setValue); }
            @Override protected void onActive() {
                super.onActive();
                String owner = uid();
                int ticket = epoch;
                if (owner == null || owner.equals(uid) || session.getValue() != SessionState.READY) return;
                remote = profile(uid).addSnapshotListener(MetadataChanges.INCLUDE, (doc, error) -> {
                    if (current(ticket, owner) && doc != null && doc.exists()
                            && !doc.getMetadata().isFromCache()) saveUser(ticket, owner, read(doc, null), () -> {});
                });
            }
            @Override protected void onInactive() {
                if (remote != null) { remote.remove(); remote = null; }
                super.onInactive();
            }
        };
    }
    @Override public LiveData<List<Contact>> observeContacts() { return cache.observeContacts(); }

    @Override public void findByPhone(String phone, ResultCallback<User> cb) {
        String normalized = Validators.normalizePhone(phone);
        if (normalized == null) { fail(cb, "INVALID_PHONE"); return; }
        String owner = uid();
        int ticket = epoch;
        if (owner == null || session.getValue() != SessionState.READY) { fail(cb, "UNAUTHENTICATED"); return; }
        index(normalized).get(Source.SERVER).onSuccessTask(doc -> {
            if (!doc.exists()) return Tasks.forException(new AccountError("NOT_FOUND"));
            return profile(Objects.requireNonNull(doc.getString("uid"))).get(Source.SERVER);
        }).addOnCompleteListener(task -> {
            if (!current(ticket, owner)) return;
            if (!task.isSuccessful()) failure(cb, task.getException());
            else if (!task.getResult().exists() || !normalized.equals(task.getResult().getString("phone"))) {
                fail(cb, "NOT_FOUND");
            } else if (owner.equals(task.getResult().getId())) fail(cb, "SELF_CONTACT");
            else ok(cb, read(task.getResult(), null));
        });
    }

    @Override public void searchByNamePrefix(String query, ResultCallback<List<User>> cb) {
        String owner = uid();
        if (owner == null || session.getValue() != SessionState.READY) { fail(cb, "UNAUTHENTICATED"); return; }
        String key = query.trim();
        if (key.isEmpty()) { ok(cb, Collections.emptyList()); return; }
        if (nameSearchDelegate != null) {
            // Route name search through /api/user-search because Firestore Rules block public users list.
            nameSearchDelegate.accept(key, cb);
            return;
        }
        fail(cb, "SEARCH_UNAVAILABLE");
    }

    @Override public void addContact(String target, ResultCallback<Void> cb) {
        String owner = uid();
        int ticket = epoch;
        if (owner == null || session.getValue() != SessionState.READY) { fail(cb, "UNAUTHENTICATED"); return; }
        if (owner.equals(target)) { fail(cb, "SELF_CONTACT"); return; }
        if (target == null || target.isEmpty() || target.contains("/")) { fail(cb, "NOT_FOUND"); return; }
        DocumentReference contact = profile(owner).collection("contacts").document(target);
        firestore.runTransaction(tx -> {
            if (tx.get(contact).exists()) throw new AccountError("CONTACT_EXISTS");
            var other = tx.get(profile(target));
            if (!other.exists()) throw new AccountError("NOT_FOUND");
            Map<String, Object> data = new HashMap<>();
            data.put("contactUid", target);
            data.put("addedAt", FieldValue.serverTimestamp());
            tx.set(contact, data);
            return read(other, null);
        }).addOnCompleteListener(task -> {
            if (!current(ticket, owner)) return;
            if (!task.isSuccessful()) { failure(cb, task.getException()); return; }
            User user = task.getResult();
            disk.execute(() -> {
                if (!current(ticket, owner)) return;
                db.runInTransaction(() -> {
                    db.users().upsert(entity(user));
                    db.contacts().insertIfAbsent(new ContactEntity(target, System.currentTimeMillis()));
                });
                main.execute(() -> { if (current(ticket, owner)) ok(cb, null); });
            });
        });
    }

    @Override public void updateProfile(String name, String phone, ResultCallback<Void> cb) {
        String owner = uid(), normalized = Validators.normalizePhone(phone);
        int ticket = epoch;
        if (owner == null || session.getValue() != SessionState.READY) { fail(cb, "UNAUTHENTICATED"); return; }
        if (!validName(name)) { fail(cb, "INVALID_NAME"); return; }
        if (normalized == null) { fail(cb, "INVALID_PHONE"); return; }
        String trimmed = name.trim();
        firestore.runTransaction(tx -> {
            var ref = profile(owner);
            var before = tx.get(ref);
            if (!before.exists()) throw new AccountError("PROFILE_REQUIRED");
            String previous = Objects.requireNonNull(before.getString("phone"));
            Object now = FieldValue.serverTimestamp();
            if (!previous.equals(normalized)) {
                var oldIndex = index(previous);
                var newIndex = index(normalized);
                var old = tx.get(oldIndex);
                var next = tx.get(newIndex);
                if (!owner.equals(old.getString("uid"))) throw new AccountError("INDEX_MISMATCH");
                if (next.exists() && !owner.equals(next.getString("uid"))) throw new AccountError("PHONE_ALREADY_EXISTS");
                if (!next.exists()) tx.set(newIndex, phoneIndexData(owner, normalized, now));
                tx.delete(oldIndex);
            }
            tx.update(ref, profileFields(trimmed, normalized, now));
            return (Void) null;
        }).addOnCompleteListener(task -> {
            if (!current(ticket, owner)) return;
            if (task.isSuccessful()) ok(cb, null); else failure(cb, task.getException());
        });
    }

    @Override public void updateAvatar(String url, ResultCallback<Void> cb) { fail(cb, "NOT_READY"); }

    public LiveData<User> observeSelf() {
        String owner = uid();
        if (owner == null) return new MutableLiveData<>();
        return androidx.lifecycle.Transformations.map(db.users().observe(owner), row ->
                row == null ? null : new User(row.uid(), row.email(), row.phone(), row.displayName(), row.avatarUrl(), row.updatedAt()));
    }

    public RegistrationDraft registrationDraft() {
        return registrationDraft != null && registrationDraft.uid().equals(uid()) ? registrationDraft : null;
    }

    public String currentEmail() {
        FirebaseUser user = auth.getCurrentUser();
        return user == null ? null : user.getEmail();
    }

    public void retrySession() { if (!authBusy && !cleaning) openSession(null); }
}
