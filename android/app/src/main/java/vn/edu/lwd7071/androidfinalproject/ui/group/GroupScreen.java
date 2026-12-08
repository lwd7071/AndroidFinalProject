package vn.edu.lwd7071.androidfinalproject.ui.group;

import android.view.View;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.snackbar.Snackbar;
import java.util.function.Consumer;
import java.util.function.Function;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;

abstract class GroupScreen extends Fragment {
    GroupScreen(int layout) { super(layout); }

    NavController nav() { return NavHostFragment.findNavController(this); }

    <T> void run(Function<GroupActions, T> task, Consumer<T> callback, Runnable failed) {
        var app = (ChatApplication) requireActivity().getApplication();
        var container = app.container();
        GroupActions store = BuildConfig.DEMO_INBOX
                ? new RoomDemoGroups(container.database(), getString(R.string.group_you))
                : new RemoteGroups(container.database(), container.auth());
        var executors = app.container().executors();
        View view = requireView();
        (BuildConfig.DEMO_INBOX ? executors.diskIO() : executors.networkIO()).execute(() -> {
            try {
                T result = task.apply(store);
                executors.mainThread().execute(() -> {
                    if (!BuildConfig.DEMO_INBOX && container.chat() != null) container.chat().syncAll(null);
                    if (getView() == view) callback.accept(result);
                });
            } catch (RuntimeException rejected) {
                executors.mainThread().execute(() -> {
                    if (getView() != view) return;
                    Snackbar.make(view, R.string.group_action_failed, Snackbar.LENGTH_SHORT).show();
                    failed.run();
                });
            }
        });
    }
}
