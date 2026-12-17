package vn.edu.lwd7071.androidfinalproject.ui.account;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.ResultCallback;
import vn.edu.lwd7071.androidfinalproject.model.User;

public final class AccountViewModel extends ViewModel {
    record State(boolean busy, String error, boolean close, User match, List<User> results, int notice) {
        State(boolean busy, String error, boolean close, User match, List<User> results) {
            this(busy, error, close, match, results, 0);
        }
    }
    private final MutableLiveData<State> state = new MutableLiveData<>(empty());
    private String loginPassword = "";

    void retainLoginPassword(String password) { loginPassword = password; }
    String takeLoginPassword() {
        String password = loginPassword;
        loginPassword = "";
        return password;
    }
    private static State empty() { return new State(false, null, false, null, Collections.emptyList()); }
    LiveData<State> state() { return state; }
    void clear() {
        if (!state.getValue().busy()) state.setValue(empty());
    }
    void select(User user) {
        State previous = state.getValue();
        if (!previous.busy() && previous.results().contains(user)) {
            state.setValue(new State(false, null, false, user, previous.results()));
        }
    }
    void search(Consumer<ResultCallback<List<User>>> operation) {
        if (state.getValue().busy()) return;
        state.setValue(new State(true, null, false, null, Collections.emptyList()));
        operation.accept(result -> {
            if (result instanceof ApiResult.Failure<?> error) {
                state.setValue(new State(false, error.code(), false, null, Collections.emptyList()));
            } else {
                List<User> results = ((ApiResult.Success<List<User>>) result).value();
                state.setValue(new State(false, results.isEmpty() ? "NAME_NOT_FOUND" : null, false, null, results));
            }
        });
    }
    <T> void perform(Consumer<ResultCallback<T>> operation, boolean close, boolean showMatch) {
        perform(operation, close, showMatch, 0);
    }

    <T> void perform(Consumer<ResultCallback<T>> operation, boolean close, boolean showMatch, int notice) {
        State previous = state.getValue();
        if (previous.busy()) return;
        User match = showMatch ? null : previous.match();
        List<User> results = showMatch ? Collections.emptyList() : previous.results();
        state.setValue(new State(true, null, false, match, results));
        operation.accept(result -> {
            if (result instanceof ApiResult.Failure<?> error) {
                state.setValue(new State(false, error.code(), false, match, results));
            } else {
                Object value = ((ApiResult.Success<?>) result).value();
                state.setValue(new State(false, null, close, showMatch ? (User) value : match, results, notice));
            }
        });
    }
}
