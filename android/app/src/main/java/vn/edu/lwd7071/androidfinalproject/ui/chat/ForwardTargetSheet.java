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
        var filtered = new ArrayList<InboxItem>();
        for (var room : allRooms) {
            if (query.isEmpty() || (room.title() != null && room.title().toLowerCase(Locale.ROOT).contains(query))) {
                filtered.add(room);
            }
        }
        adapter.submitList(filtered);
        binding.forwardEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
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
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(android.R.layout.simple_list_item_1, parent, false);
            int padH = parent.getResources().getDimensionPixelSize(R.dimen.spacing_12);
            v.setMinimumHeight(parent.getResources().getDimensionPixelSize(R.dimen.touch_target_min));
            v.setPadding(padH, padH, padH, padH);
            return new Row(v);
        }

        @Override public void onBindViewHolder(@NonNull Row holder, int position) {
            InboxItem item = getItem(position);
            holder.label.setText(item.title());
            holder.itemView.setOnClickListener(v -> onPick.accept(item));
        }

        static final class Row extends RecyclerView.ViewHolder {
            final TextView label;
            Row(View view) {
                super(view);
                this.label = view.findViewById(android.R.id.text1);
            }
        }
    }
}
