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
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentChatBinding;

public final class ChatFragment extends Fragment {
    private FragmentChatBinding binding;

    public ChatFragment() { super(R.layout.fragment_chat); }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        binding = FragmentChatBinding.bind(view);
        String id = ChatFragmentArgs.fromBundle(requireArguments()).getConversationId();
        var app = (ChatApplication) requireActivity().getApplication();
        var factory = ViewModelProvider.Factory.from(new ViewModelInitializer<>(ChatViewModel.class,
                extras -> new ChatViewModel(id, BuildConfig.DEMO_INBOX,
                        app.container().inboxRepository(), SavedStateHandleSupport.createSavedStateHandle(extras))));
        var model = new ViewModelProvider(this, factory).get(ChatViewModel.class);
        var adapter = new MessageAdapter(model::retry);
        var layout = new LinearLayoutManager(requireContext());
        layout.setStackFromEnd(true);
        binding.chatMessages.setLayoutManager(layout);
        binding.chatMessages.setAdapter(adapter);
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
            model.send(binding.chatInput.getText() == null ? "" : binding.chatInput.getText().toString());
            binding.chatInput.setText("");
        });
        model.screen().observe(getViewLifecycleOwner(), screen -> {
            if (screen.found() && screen.title() != null) {
                // The activity toolbar owns navigation; update its visible conversation title only.
                android.view.View activityToolbar = requireActivity().findViewById(R.id.toolbar);
                if (activityToolbar instanceof com.google.android.material.appbar.MaterialToolbar bar)
                    bar.setTitle(screen.title());
            }
            binding.chatNotice.setText(!screen.found() ? R.string.chat_missing
                    : screen.demo() && id.startsWith("demo-direct-") ? R.string.chat_demo_notice
                    : R.string.chat_unavailable);
            boolean enabled = screen.found() && screen.demo() && id.startsWith("demo-direct-");
            binding.chatInput.setEnabled(enabled);
            updateSend(model);
            adapter.submitList(screen.messages(), () -> {
                if (binding != null && adapter.getItemCount() > 0)
                    binding.chatMessages.scrollToPosition(adapter.getItemCount() - 1);
            });
        });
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
