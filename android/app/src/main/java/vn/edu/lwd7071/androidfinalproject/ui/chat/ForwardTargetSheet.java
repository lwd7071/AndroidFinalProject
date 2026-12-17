package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.databinding.SheetForwardTargetBinding;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

/** Bottom sheet picker to forward a message to another conversation. */
public final class ForwardTargetSheet extends BottomSheetDialogFragment {
    public static final String TAG = "forward-target-sheet";
    public static final String REQUEST_KEY = "forward-target-result";
    public static final String RESULT_CONVERSATION_ID = "conversationId";
    public static final String RESULT_CONVERSATION_TITLE = "conversationTitle";

    private SheetForwardTargetBinding binding;
    private List<InboxItem> allRooms = Collections.emptyList();
    private String query = "";
    private TargetAdapter adapter;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = SheetForwardTargetBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ViewCompat.setAccessibilityHeading(binding.forwardSheetTitle, true);
        adapter = new TargetAdapter(room -> {
            Bundle out = new Bundle();
            out.putString(RESULT_CONVERSATION_ID, room.conversationId());
            out.putString(RESULT_CONVERSATION_TITLE, room.title());
            getParentFragmentManager().setFragmentResult(REQUEST_KEY, out);
            dismiss();
        });
        binding.forwardList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.forwardList.setAdapter(adapter);
        binding.forwardSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        var app = (ChatApplication) requireActivity().getApplication();
        app.container().inboxRepository().observeInbox().observe(getViewLifecycleOwner(), state -> {
            if (state instanceof UiState.Content<List<InboxItem>> content) allRooms = content.data();
            else if (state instanceof UiState.Stale<List<InboxItem>> stale) allRooms = stale.data();
            else if (state instanceof UiState.Refreshing<List<InboxItem>> refreshing) allRooms = refreshing.data();
            applyFilter();
        });
    }

    private void applyFilter() {
        if (binding == null || adapter == null) return;
        var filtered = filterTargets(allRooms, query);
        adapter.submitList(filtered);
        binding.forwardEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    static List<InboxItem> filterTargets(List<InboxItem> rooms, String rawQuery) {
        if (rooms == null || rooms.isEmpty()) return Collections.emptyList();
        String needle = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) return new ArrayList<>(rooms);
        var filtered = new ArrayList<InboxItem>();
        for (var room : rooms) {
            if (room.title() != null && room.title().toLowerCase(Locale.ROOT).contains(needle)) {
                filtered.add(room);
            }
        }
        return filtered;
    }

    @Override public void onDestroyView() {
        if (binding != null) binding.forwardList.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }

    private static final class TargetAdapter extends androidx.recyclerview.widget.ListAdapter<InboxItem, TargetAdapter.Row> {
        private final java.util.function.Consumer<InboxItem> onPick;

        TargetAdapter(java.util.function.Consumer<InboxItem> onPick) {
            super(new androidx.recyclerview.widget.DiffUtil.ItemCallback<>() {
                @Override public boolean areItemsTheSame(@NonNull InboxItem a, @NonNull InboxItem b) {
                    return a.conversationId().equals(b.conversationId());
                }
                @Override public boolean areContentsTheSame(@NonNull InboxItem a, @NonNull InboxItem b) {
                    return a.equals(b);
                }
            });
            this.onPick = onPick;
        }

        @NonNull @Override public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            var itemBinding = vn.edu.lwd7071.androidfinalproject.databinding.ItemForwardTargetBinding
                    .inflate(LayoutInflater.from(parent.getContext()), parent, false);
            return new Row(itemBinding);
        }

        @Override public void onBindViewHolder(@NonNull Row holder, int position) {
            InboxItem item = getItem(position);
            String title = item.title() == null ? "" : item.title();
            String initial = title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase(Locale.ROOT);
            vn.edu.lwd7071.androidfinalproject.ui.AvatarImage.bindWithInitial(
                    holder.binding.forwardTargetAvatar,
                    holder.binding.forwardTargetInitial,
                    item.avatarUrl(),
                    initial);
            holder.binding.forwardTargetTitle.setText(title);
            holder.binding.forwardTargetType.setText(
                    item.isGroup() ? R.string.chat_forward_group : R.string.chat_forward_direct);
            holder.itemView.setOnClickListener(v -> onPick.accept(item));
        }

        static final class Row extends RecyclerView.ViewHolder {
            final vn.edu.lwd7071.androidfinalproject.databinding.ItemForwardTargetBinding binding;
            Row(vn.edu.lwd7071.androidfinalproject.databinding.ItemForwardTargetBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
