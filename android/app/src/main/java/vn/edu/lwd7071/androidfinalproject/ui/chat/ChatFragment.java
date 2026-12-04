package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.ViewModelInitializer;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.snackbar.Snackbar;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentChatBinding;

public final class ChatFragment extends Fragment {
    private FragmentChatBinding binding;
    private ChatViewModel model;
    private String restoreAnchor;
    private int restoreOffset;

    public ChatFragment() { super(R.layout.fragment_chat); }

    public static ChatFragment forPane(String conversationId) {
        var fragment = new ChatFragment();
        fragment.setArguments(new ChatFragmentArgs.Builder(conversationId).build().toBundle());
        return fragment;
    }

    public String conversationId() {
        return ChatFragmentArgs.fromBundle(requireArguments()).getConversationId();
    }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        binding = FragmentChatBinding.bind(view);
        String id = conversationId();
        boolean embedded = getParentFragment() instanceof vn.edu.lwd7071.androidfinalproject.ui.inbox.ConversationListFragment;
        binding.chatPaneTitle.setVisibility(embedded ? View.VISIBLE : View.GONE);
        binding.chatGroupInfo.setVisibility(BuildConfig.DEMO_INBOX && id.startsWith("demo-group") ? View.VISIBLE : View.GONE);
        binding.chatGroupInfo.setOnClickListener(v ->
                androidx.navigation.fragment.NavHostFragment.findNavController(this)
                        .navigate(R.id.groupInfoFragment,
                                new vn.edu.lwd7071.androidfinalproject.ui.group.GroupInfoFragmentArgs.Builder(id).build().toBundle()));
        var app = (ChatApplication) requireActivity().getApplication();
        var factory = ViewModelProvider.Factory.from(new ViewModelInitializer<>(ChatViewModel.class,
                extras -> new ChatViewModel(id, BuildConfig.DEMO_INBOX,
                        app.container().inboxRepository(), SavedStateHandleSupport.createSavedStateHandle(extras),
                        app.container().chat())));
        model = new ViewModelProvider(this, factory).get(ChatViewModel.class);
        restoreAnchor = model.anchorId();
        restoreOffset = model.anchorOffset();
        var adapter = new MessageAdapter(model::retry);
        var layout = new LinearLayoutManager(requireContext());
        layout.setStackFromEnd(true);
        binding.chatMessages.setLayoutManager(layout);
        // SavedStateHandle restores the message ID along with the Room window limit.
        binding.chatMessages.setSaveEnabled(false);
        binding.chatMessages.setAdapter(adapter);
        Runnable markVisible = () -> {
            if (binding == null || !isResumed()) return;
            int firstVisible = layout.findFirstVisibleItemPosition();
            int lastVisible = Math.min(layout.findLastVisibleItemPosition(), adapter.getItemCount() - 1);
            int top = binding.chatMessages.getPaddingTop();
            int bottom = binding.chatMessages.getHeight() - binding.chatMessages.getPaddingBottom();
            for (int position = lastVisible; firstVisible >= 0 && position >= firstVisible; position--) {
                var row = adapter.getCurrentList().get(position);
                View child = layout.findViewByPosition(position);
                if (!row.confirmed() || child == null || layout.getDecoratedBottom(child) > bottom) continue;
                if (layout.getDecoratedTop(child) >= top || layout.getDecoratedMeasuredHeight(child) > bottom - top) {
                    model.markVisible(row.id());
                    return;
                }
            }
        };
        binding.chatMessages.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private boolean requestedPage;

            private void requestPageAtTop(RecyclerView recycler) {
                int first = layout.findFirstVisibleItemPosition();
                if (!requestedPage && first >= 0 && first <= 1
                        && recycler.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
                    requestedPage = true;
                    model.loadOlder();
                }
            }

            @Override public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                int first = layout.findFirstVisibleItemPosition();
                View firstView = layout.findViewByPosition(first);
                if (restoreAnchor != null && first >= 0) {
                    int last = Math.min(layout.findLastVisibleItemPosition(), adapter.getItemCount() - 1);
                    for (int i = first; i <= last; i++) {
                        if (restoreAnchor.equals(adapter.getCurrentList().get(i).id())) {
                            restoreAnchor = null;
                            break;
                        }
                    }
                }
                if (restoreAnchor == null && firstView != null && first >= 0 && first < adapter.getItemCount()) {
                    model.rememberPosition(adapter.getCurrentList().get(first).id(),
                            firstView.getTop() - recycler.getPaddingTop());
                }
                markVisible.run();
                if (dy < 0) requestPageAtTop(recycler);
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView recycler, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) requestedPage = false;
                else if (state == RecyclerView.SCROLL_STATE_DRAGGING) requestPageAtTop(recycler);
            }
        });
        binding.chatInput.setSaveEnabled(false);
        binding.chatInput.setText(model.draft());
        binding.chatInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                model.setDraft(s.toString());
                updateSend(model);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        binding.chatSend.setOnClickListener(v -> {
            model.send(binding.chatInput.getText() == null ? "" : binding.chatInput.getText().toString(), () -> {
                if (binding != null && model.draft().isEmpty()) binding.chatInput.setText("");
            });
        });
        Integer displayedErrors = model.errors().getValue();
        model.errors().observe(getViewLifecycleOwner(), count -> {
            if (!count.equals(displayedErrors)) Snackbar.make(binding.getRoot(), R.string.chat_action_error,
                    Snackbar.LENGTH_SHORT).show();
        });
        model.screen().observe(getViewLifecycleOwner(), screen -> {
            if (screen.found() && screen.title() != null) {
                if (embedded) binding.chatPaneTitle.setText(screen.title());
                else if (requireActivity().findViewById(R.id.toolbar)
                        instanceof com.google.android.material.appbar.MaterialToolbar bar) bar.setTitle(screen.title());
            }
            binding.chatNotice.setText(!screen.found() ? R.string.chat_missing
                    : screen.demo() && id.startsWith("demo-direct-") ? R.string.chat_demo_notice
                    : R.string.chat_unavailable);
            boolean enabled = model.composerAvailable();
            binding.chatNotice.setVisibility(enabled && !screen.demo() ? View.GONE : View.VISIBLE);
            binding.chatInput.setEnabled(enabled);
            updateSend(model);
            var before = adapter.getCurrentList();
            int first = layout.findFirstVisibleItemPosition();
            View firstView = layout.findViewByPosition(first);
            boolean restoring = restoreAnchor != null;
            String anchorId = restoring ? restoreAnchor
                    : first >= 0 && first < before.size() ? before.get(first).id() : null;
            int offset = restoring ? restoreOffset
                    : firstView == null ? 0 : firstView.getTop() - binding.chatMessages.getPaddingTop();
            boolean bottom = before.isEmpty() || first >= 0 && !binding.chatMessages.canScrollVertically(1);
            adapter.submitList(screen.messages(), () -> {
                if (binding == null || adapter.getItemCount() == 0) return;
                int anchor = -1;
                if (anchorId != null) {
                    for (int i = 0; i < adapter.getItemCount(); i++) {
                        if (anchorId.equals(adapter.getCurrentList().get(i).id())) { anchor = i; break; }
                    }
                }
                boolean prepended = anchor >= 0 && (restoring || anchor > first);
                if (restoring && anchor < 0) restoreAnchor = null;
                if (bottom && !prepended) binding.chatMessages.scrollToPosition(adapter.getItemCount() - 1);
                else if (anchor >= 0) layout.scrollToPositionWithOffset(anchor, offset);
                binding.chatMessages.postOnAnimation(markVisible);
            });
        });
    }

    @Override public void onSaveInstanceState(@NonNull Bundle outState) {
        if (binding != null && restoreAnchor == null
                && binding.chatMessages.getLayoutManager() instanceof LinearLayoutManager layout
                && binding.chatMessages.getAdapter() instanceof MessageAdapter adapter) {
            int first = layout.findFirstVisibleItemPosition();
            View row = layout.findViewByPosition(first);
            if (row != null && first >= 0 && first < adapter.getItemCount()) {
                model.rememberPosition(adapter.getCurrentList().get(first).id(),
                        row.getTop() - binding.chatMessages.getPaddingTop());
            }
        }
        super.onSaveInstanceState(outState);
    }

    @Override public void onStart() {
        super.onStart();
        model.startWatching();
    }

    @Override public void onStop() {
        model.stopWatching();
        super.onStop();
    }

    @Override public void onResume() {
        super.onResume();
        vn.edu.lwd7071.androidfinalproject.ui.notification.MessageNotifier.enter(
                (ChatApplication) requireActivity().getApplication(), conversationId());
    }

    @Override public void onPause() {
        vn.edu.lwd7071.androidfinalproject.ui.notification.MessageNotifier.leave(conversationId());
        super.onPause();
    }

    private void updateSend(ChatViewModel model) {
        boolean enabled = model.canSend(binding.chatInput.getText() == null
                ? "" : binding.chatInput.getText().toString());
        binding.chatSend.setEnabled(enabled);
        binding.chatSend.setAlpha(enabled ? 1f : .4f);
    }

    @Override public void onDestroyView() {
        binding.chatMessages.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }
}
