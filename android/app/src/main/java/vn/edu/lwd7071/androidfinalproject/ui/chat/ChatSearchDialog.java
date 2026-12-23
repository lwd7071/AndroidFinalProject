package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.DialogChatSearchBinding;

/** Dialog tìm kiếm tin nhắn trong hội thoại theo Convo Design System. */
final class ChatSearchDialog {
    private ChatSearchDialog() {}

    static void show(ChatFragment fragment, String room) {
        var context = fragment.requireContext();
        var b = DialogChatSearchBinding.inflate(LayoutInflater.from(context));
        var session = new ChatSearchSession();
        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.chat_search)
                .setView(b.getRoot())
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        var adapter = new HitAdapter(hit -> {
            dialog.dismiss();
            fragment.model().jumpTo(hit.id());
        });
        b.searchResultsList.setLayoutManager(new LinearLayoutManager(context));
        b.searchResultsList.setAdapter(adapter);

        Runnable submit = () -> {
            if (!b.searchSubmitButton.isEnabled()) return;
            String value = b.searchQueryInput.getText() == null ? "" : b.searchQueryInput.getText().toString();
            if (!session.prepare(value, b.searchCachedSwitch.isChecked())) return;
            if (session.hits().isEmpty()) {
                adapter.submitList(new ArrayList<>(session.hits()));
                b.searchResultsList.setVisibility(View.GONE);
            }
            b.searchSubmitButton.setEnabled(false);
            b.searchQueryInput.setEnabled(false);
            b.searchCachedSwitch.setEnabled(false);
            fragment.model().repository().searchMessages(room, session.query(), session.cursor(), session.local(),
                    result -> {
                        if (!dialog.isShowing()) return;
                        b.searchSubmitButton.setEnabled(true);
                        b.searchQueryInput.setEnabled(true);
                        b.searchCachedSwitch.setEnabled(true);
                        if (result instanceof ApiResult.Success<ChatRepository.SearchPage> success) {
                            session.append(success.value());
                            adapter.submitList(new ArrayList<>(session.hits()));
                            b.searchResultsList.setVisibility(session.hits().isEmpty() ? View.GONE : View.VISIBLE);
                            b.searchStatus.setTextColor(ContextCompat.getColor(context, R.color.convo_secondary));
                            var resources = context.getResources();
                            int matches = session.hits().size();
                            String total = resources.getQuantityString(R.plurals.chat_search_total, matches, matches);
                            if (session.hasMore()) {
                                int scanned = session.scanned();
                                String scannedLabel = resources.getQuantityString(R.plurals.chat_search_scanned, scanned, scanned);
                                b.searchStatus.setText(context.getString(R.string.chat_search_progress, total, scannedLabel));
                            } else {
                                b.searchStatus.setText(total);
                            }
                            b.searchSubmitButton.setText(session.hasMore() ? R.string.chat_search_more : R.string.chat_search);
                        } else {
                            b.searchStatus.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                                    b.searchStatus, androidx.appcompat.R.attr.colorError));
                            b.searchStatus.setText(R.string.chat_search_failed);
                        }
                    });
        };

        b.searchSubmitButton.setOnClickListener(v -> submit.run());
        b.searchQueryInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH && actionId != EditorInfo.IME_ACTION_DONE) return false;
            submit.run();
            return true;
        });
        b.searchQueryInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                b.searchSubmitButton.setText(R.string.chat_search);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        b.searchCachedSwitch.setOnCheckedChangeListener((button, checked) -> b.searchSubmitButton.setText(R.string.chat_search));
        dialog.show();
    }

    private static final class HitAdapter extends ListAdapter<ChatRepository.SearchHit, HitAdapter.Row> {
        private final java.util.function.Consumer<ChatRepository.SearchHit> onPick;

        HitAdapter(java.util.function.Consumer<ChatRepository.SearchHit> onPick) {
            super(new DiffUtil.ItemCallback<>() {
                @Override public boolean areItemsTheSame(@NonNull ChatRepository.SearchHit oldItem, @NonNull ChatRepository.SearchHit newItem) {
                    return oldItem.id().equals(newItem.id());
                }

                @Override public boolean areContentsTheSame(@NonNull ChatRepository.SearchHit oldItem, @NonNull ChatRepository.SearchHit newItem) {
                    return oldItem.equals(newItem);
                }
            });
            this.onPick = onPick;
        }

        @NonNull @Override public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chat_search_hit, parent, false);
            return new Row(v);
        }

        @Override public void onBindViewHolder(@NonNull Row holder, int position) {
            var hit = getItem(position);
            String text = hit.text() == null ? "" : hit.text();
            var span = new SpannableString(text);
            var range = ChatSearchSession.clampRange(text.length(), hit.start(), hit.end());
            if (range.end() > range.start()) {
                int accent = ContextCompat.getColor(holder.label.getContext(), R.color.convo_accent);
                span.setSpan(new StyleSpan(Typeface.BOLD), range.start(), range.end(), 0);
                span.setSpan(new ForegroundColorSpan(accent), range.start(), range.end(), 0);
            }
            holder.label.setText(span);
            holder.itemView.setOnClickListener(v -> onPick.accept(hit));
        }

        static final class Row extends RecyclerView.ViewHolder {
            final TextView label;
            Row(View itemView) {
                super(itemView);
                this.label = itemView.findViewById(R.id.search_hit_text);
            }
        }
    }
}
