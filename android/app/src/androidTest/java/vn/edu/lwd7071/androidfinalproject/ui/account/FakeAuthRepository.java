package vn.edu.lwd7071.androidfinalproject.ui.account;

import androidx.lifecycle.MutableLiveData;

import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.AuthRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.ResultCallback;
import vn.edu.lwd7071.androidfinalproject.model.User;

/** Scriptable Auth fake for testing account UI without Firebase. Call on main. */
final class FakeAuthRepository implements AuthRepository {
    private final MutableLiveData<SessionState> session = new MutableLiveData<>(SessionState.SIGNED_OUT);
    private ResultCallback<User> pending;
    int profileRequests;

    @Override public MutableLiveData<SessionState> observeSession() { return session; }
    @Override public void signIn(String email, String password, ResultCallback<User> callback) {
        profileRequests++;
        pending = callback;
    }
    @Override public void register(String email, String password, String name, String phone, ResultCallback<User> callback) {
        signIn(email, password, callback);
    }
    @Override public void completeProfile(String name, String phone, ResultCallback<User> callback) {
        signIn(null, null, callback);
    }
    @Override public void changePassword(String current, String next, ResultCallback<Void> callback) {
        callback.onResult(new ApiResult.Success<>(null));
    }
    @Override public void signOut(ResultCallback<Void> callback) {
        session.setValue(SessionState.SIGNED_OUT);
        callback.onResult(new ApiResult.Success<>(null));
    }
    void respond(SessionState state, ApiResult<User> result) {
        session.setValue(state);
        ResultCallback<User> callback = pending;
        pending = null;
        callback.onResult(result);
    }
}
