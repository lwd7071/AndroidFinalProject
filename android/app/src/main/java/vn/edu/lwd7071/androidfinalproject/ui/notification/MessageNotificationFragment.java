package vn.edu.lwd7071.androidfinalproject.ui.notification;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ui.chat.ChatFragmentArgs;

public final class MessageNotificationFragment extends Fragment {
    private boolean checking;

    public MessageNotificationFragment() { super(R.layout.fragment_session_loading); }

    @Override public void onViewCreated(@NonNull View view, Bundle saved) {
        checking = false;
        var app = (ChatApplication) requireActivity().getApplication();
        var args = MessageNotificationFragmentArgs.fromBundle(requireArguments());
        if (BuildConfig.DEMO_INBOX || !app.container().isFirebaseConfigured()) {
            route(BuildConfig.DEMO_INBOX ? R.id.inboxFragment : R.id.loginFragment, null);
            return;
        }
        app.container().accounts().observeSession().observe(getViewLifecycleOwner(), state -> {
            switch (state) {
                case CHECKING_PROFILE -> { }
                case SIGNED_OUT -> route(R.id.loginFragment, null);
                case NEEDS_PROFILE -> route(R.id.completeProfileFragment, null);
                case READY -> {
                    if (!args.getRecipientUid().equals(MessageNotifier.currentUid(app))) route(R.id.inboxFragment, null);
                    else if (!checking) {
                        checking = true;
                        app.container().executors().networkIO().execute(() -> {
                            boolean allowed;
                            try {
                                allowed = MessageNotifier.canRead(app, args.getRecipientUid(), args.getConversationId());
                            } catch (InterruptedException cancelled) {
                                Thread.currentThread().interrupt();
                                allowed = false;
                            } catch (Exception unavailable) {
                                allowed = false;
                            }
                            boolean canOpen = allowed;
                            app.container().executors().mainThread().execute(() -> {
                                if (getView() != view) return;
                                String uid = MessageNotifier.currentUid(app);
                                if (uid == null) route(R.id.loginFragment, null);
                                else if (!canOpen || !uid.equals(args.getRecipientUid())) route(R.id.inboxFragment, null);
                                else route(R.id.inboxChatFragment,
                                        new ChatFragmentArgs.Builder(args.getConversationId()).build().toBundle());
                            });
                        });
                    }
                }
            }
        });
    }

    private void route(int destination, Bundle args) {
        var nav = NavHostFragment.findNavController(this);
        if (nav.getCurrentDestination() == null || nav.getCurrentDestination().getId() != R.id.messageNotificationFragment) return;
        var reset = new NavOptions.Builder().setPopUpTo(R.id.main_nav, true).build();
        if (destination == R.id.inboxChatFragment) {
            nav.navigate(R.id.inboxFragment, null, reset);
            nav.navigate(destination, args);
        } else nav.navigate(destination, args, reset);
    }
}
