package vn.edu.lwd7071.androidfinalproject.ui.inbox;

import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.Manifest;
import android.os.Build;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.ViewModelInitializer;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.InboxContentBinding;
import vn.edu.lwd7071.androidfinalproject.ui.MainActivity;
import vn.edu.lwd7071.androidfinalproject.ui.chat.ChatFragment;

public final class ConversationListFragment extends Fragment {
    public static final String OPEN_CONVERSATION_RESULT = "openConversationResult";

    private final androidx.activity.result.ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {});
    private InboxContentBinding binding;
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback callback;
    private InboxViewModel.Screen screen;

    public ConversationListFragment() { super(R.layout.fragment_inbox); }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        binding = InboxContentBinding.bind(view.findViewById(R.id.inbox_content));
        // Landscape and compact windows keep the final rows clear; Contacts remains the new-chat entry.
        boolean shortWindow = getResources().getConfiguration().screenHeightDp < 500;
        if (shortWindow) {
            binding.inboxNewMessage.setVisibility(View.GONE);
            binding.inboxList.setPadding(0, 0, 0,
                    getResources().getDimensionPixelSize(R.dimen.inbox_short_list_padding));
        }
        var app = (ChatApplication) requireActivity().getApplication();
        var factory = ViewModelProvider.Factory.from(new ViewModelInitializer<>(InboxViewModel.class,
                extras -> new InboxViewModel(app.container().inboxRepository(),
                        SavedStateHandleSupport.createSavedStateHandle(extras))));
        var model = new ViewModelProvider(this, factory).get(InboxViewModel.class);
        var nav = NavHostFragment.findNavController(this);
        View pane = view.findViewById(R.id.inbox_chat_pane);
        if (pane != null) model.selectedConversation().observe(getViewLifecycleOwner(), id -> {
            view.findViewById(R.id.inbox_select_conversation).setVisibility(id == null ? View.VISIBLE : View.GONE);
            var manager = getChildFragmentManager();
            Fragment current = manager.findFragmentById(R.id.inbox_chat_pane);
            if (id == null && current != null) manager.beginTransaction().remove(current).commit();
            else if (id != null && (!(current instanceof ChatFragment chat) || !id.equals(chat.conversationId()))) {
                manager.beginTransaction().setReorderingAllowed(true)
                        .replace(R.id.inbox_chat_pane, ChatFragment.forPane(id)).commit();
            }
        });
        if (pane != null) {
            var results = nav.getBackStackEntry(R.id.inboxFragment).getSavedStateHandle();
            results.<String>getLiveData(OPEN_CONVERSATION_RESULT).observe(getViewLifecycleOwner(), id -> {
                if (id == null) return;
                model.openConversationWhenAvailable(id);
                results.set(OPEN_CONVERSATION_RESULT, null);
            });
        }
        var chat = app.container().chat();
        boolean managesInbox = chat != null && chat.canDeliver();
        var adapter = new InboxAdapter(id -> {
            if (nav.getCurrentDestination() != null && nav.getCurrentDestination().getId() == R.id.inboxFragment) {
                if (pane != null) model.selectConversation(id);
                else nav.navigate(ConversationListFragmentDirections.actionInboxToConversation(id));
            }
        }, managesInbox ? row -> showConversationActions(chat, row) : null);
        binding.inboxArchived.setVisibility(managesInbox ? View.VISIBLE : View.GONE);
        binding.inboxArchived.setOnClickListener(v -> model.toggleArchived());
        adapter.setStateRestorationPolicy(androidx.recyclerview.widget.RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        binding.inboxList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.inboxList.setAdapter(adapter);
        if (requireActivity() instanceof MainActivity main) {
            int threshold = Math.round(12 * getResources().getDisplayMetrics().density);
            binding.inboxList.addOnScrollListener(new RecyclerView.OnScrollListener() {
                private int delta;
                @Override public void onScrolled(@NonNull RecyclerView list, int dx, int dy) {
                    if (dy == 0) return;
                    if (Integer.signum(delta) != Integer.signum(dy)) delta = 0;
                    delta += dy;
                    if (Math.abs(delta) >= threshold) {
                        main.setInboxNavigationCompact(delta > 0);
                        delta = 0;
                    }
                }
            });
        }
        binding.inboxRefresh.setEnabled(model.canRefresh());
        binding.inboxRefresh.setOnRefreshListener(model::refresh);
        binding.inboxRetry.setOnClickListener(button -> model.refresh());
        binding.inboxSearch.setSaveEnabled(false);
        binding.inboxSearch.setText(model.query());
        binding.inboxSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                model.setQuery(s.toString());
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        binding.inboxFilters.check(switch (model.folder()) {
            case DIRECT -> R.id.inbox_direct;
            case GROUP -> R.id.inbox_group;
            case UNREAD -> R.id.inbox_unread;
            default -> R.id.inbox_all;
        });
        binding.inboxFilters.setOnCheckedStateChangeListener((group, ids) -> {
            if (ids.contains(R.id.inbox_direct)) model.setFolder(InboxViewModel.Folder.DIRECT);
            else if (ids.contains(R.id.inbox_group)) model.setFolder(InboxViewModel.Folder.GROUP);
            else if (ids.contains(R.id.inbox_unread)) model.setFolder(InboxViewModel.Folder.UNREAD);
            else model.setFolder(InboxViewModel.Folder.ALL);
        });
        binding.inboxNewMessage.setOnClickListener(v -> {
            BottomNavigationView bottom = requireActivity().findViewById(R.id.bottom_navigation);
            bottom.setSelectedItemId(R.id.contactsFragment);
        });
        connectivity = requireContext().getSystemService(ConnectivityManager.class);
        model.screen().observe(getViewLifecycleOwner(), next -> {
            screen = next;
            adapter.submitList(next.items());
            binding.inboxArchived.setText(next.archived() ? R.string.inbox_return : R.string.inbox_archived);
            binding.inboxRefresh.setRefreshing(next.refreshing());
            binding.inboxRetry.setVisibility(next.failed() && model.canRefresh() ? View.VISIBLE : View.GONE);
            binding.inboxProgress.setVisibility(next.loading() ? View.VISIBLE : View.GONE);
            boolean empty = !next.loading() && next.items().isEmpty();
            binding.inboxStatus.setVisibility(empty ? View.VISIBLE : View.GONE);
            binding.inboxStatus.setText(next.failed() && !next.hasCache() ? R.string.inbox_error
                    : next.filtered() ? R.string.inbox_no_matches
                    : next.archived() ? R.string.inbox_archived_empty : R.string.inbox_empty);
            updateBanner();
        });
    }

    private void showConversationActions(vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository chat,
            vn.edu.lwd7071.androidfinalproject.model.InboxItem room) {
        boolean pinned = room.pinnedAtMs() > 0;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setTitle(room.title())
                .setItems(new CharSequence[] {
                    getText(pinned ? R.string.inbox_unpin : R.string.inbox_pin),
                    getText(room.archived() ? R.string.inbox_unarchive : R.string.inbox_archive),
                    getText(R.string.inbox_mute)
                }, (dialog, index) -> {
                    if (index == 0) updatePreference(chat, room, "pin", !pinned);
                    else if (index == 1) updatePreference(chat, room, "archive", !room.archived());
                    else new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.inbox_mute).setItems(new CharSequence[] {
                                getText(R.string.inbox_unmute), getText(R.string.inbox_mute_hour),
                                getText(R.string.inbox_mute_eight), getText(R.string.inbox_mute_day),
                                getText(R.string.inbox_mute_forever)
                            }, (which, duration) -> updatePreference(chat, room, "mute",
                                    new int[]{0, 1, 8, 24, -1}[duration])).show();
                }).show();
    }

    private void updatePreference(vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository chat,
            vn.edu.lwd7071.androidfinalproject.model.InboxItem room, String action, Object value) {
        chat.changePreference(room.conversationId(), action, value, result -> {
            if (binding != null && result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Failure<?>) {
                com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), R.string.chat_action_error,
                        com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
            }
        });
    }

    @Override public void onResume() {
        super.onResume();
        var app = (ChatApplication) requireActivity().getApplication();
        if (!vn.edu.lwd7071.androidfinalproject.BuildConfig.DEMO_INBOX && app.container().isFirebaseConfigured()
                && Build.VERSION.SDK_INT >= 33
                && !vn.edu.lwd7071.androidfinalproject.core.PermissionRequester.hasPermission(
                        requireContext(), Manifest.permission.POST_NOTIFICATIONS)) {
            var preferences = requireContext().getSharedPreferences("notifications", 0);
            if (!preferences.getBoolean("requested", false)) {
                preferences.edit().putBoolean("requested", true).apply();
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    @Override public void onStart() {
        super.onStart();
        callback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(@NonNull Network network) { scheduleBanner(this); }
            @Override public void onLost(@NonNull Network network) { scheduleBanner(this); }
            @Override public void onCapabilitiesChanged(@NonNull Network network,
                    @NonNull NetworkCapabilities capabilities) { scheduleBanner(this); }
        };
        if (connectivity != null) connectivity.registerDefaultNetworkCallback(callback);
        updateBanner();
    }

    private void scheduleBanner(ConnectivityManager.NetworkCallback source) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (source == callback) updateBanner();
        });
    }

    private void updateBanner() {
        if (binding == null) return;
        var caps = connectivity == null ? null : connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
        boolean offline = caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        boolean stale = screen != null && screen.hasCache() && screen.failed();
        binding.inboxBanner.setVisibility(offline || stale ? View.VISIBLE : View.GONE);
        binding.inboxBanner.setText(offline ? R.string.inbox_offline : R.string.inbox_stale);
    }

    @Override public void onStop() {
        if (connectivity != null && callback != null) connectivity.unregisterNetworkCallback(callback);
        callback = null;
        super.onStop();
    }

    @Override public void onDestroyView() {
        binding.inboxList.setAdapter(null);
        binding = null;
        screen = null;
        super.onDestroyView();
    }
}
