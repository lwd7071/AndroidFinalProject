package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.net.ConnectivityManager;
import android.widget.ArrayAdapter;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository.SummaryItem;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository.UnreadSummary;

final class ChatSummaryDialog {
    private final ChatFragment fragment;
    private AlertDialog active;

    ChatSummaryDialog(ChatFragment fragment) {
        this.fragment = fragment;
    }

    void show(String after, String through) {
        if (active != null) return;
        var network = fragment.requireContext().getSystemService(ConnectivityManager.class);
        if (network != null && network.getActiveNetwork() == null) {
            showStatus(R.string.chat_summary_offline);
            return;
        }
        track(builder().setMessage(R.string.chat_summary_disclosure)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.chat_summary_continue, (dialog, which) -> request(after, through))
                .show());
    }

    private void request(String after, String through) {
        var progress = builder().setMessage(R.string.chat_summary_loading)
                .setNegativeButton(android.R.string.cancel, null).show();
        track(progress);
        fragment.model().repository().summarizeUnread(fragment.conversationId(), after, through, result -> {
                    if (active != progress) return;
                    progress.dismiss();
                    if (result instanceof ApiResult.Success<UnreadSummary> success) {
                        showResult(success.value());
                    } else if (result instanceof ApiResult.Failure<UnreadSummary> failure) {
                        showStatus(switch (failure.code()) {
                            case "SUMMARY_RATE_LIMITED" -> R.string.chat_summary_rate_limited;
                            case "SUMMARY_RANGE_EXPIRED" -> R.string.chat_summary_changed;
                            default -> R.string.chat_summary_unavailable;
                        });
                    }
                });
    }

    private void showResult(UnreadSummary summary) {
        if (summary.messageCount() == 0) {
            showStatus(summary.truncated() ? R.string.chat_summary_empty_limited : R.string.chat_summary_empty);
            return;
        }
        var labels = new ArrayList<CharSequence>();
        var sources = new ArrayList<String>();
        if (summary.truncated()) {
            labels.add(fragment.getResources().getQuantityString(R.plurals.chat_summary_limited,
                    summary.messageCount(), summary.messageCount()));
            sources.add(null);
        }
        addSection(labels, sources, R.string.chat_summary_highlight, summary.highlights());
        addSection(labels, sources, R.string.chat_summary_decision, summary.decisions());
        addSection(labels, sources, R.string.chat_summary_action, summary.actionItems());
        if (summary.highlights().isEmpty() && summary.decisions().isEmpty() && summary.actionItems().isEmpty()) {
            labels.add(fragment.getText(R.string.chat_summary_no_details));
            sources.add(null);
        }
        var adapter = new ArrayAdapter<>(fragment.requireContext(), android.R.layout.simple_list_item_1, labels) {
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int position) { return sources.get(position) != null; }
        };
        track(builder().setAdapter(adapter, (dialog, position) -> {
            String source = sources.get(position);
            if (source != null) fragment.model().jumpTo(source);
        }).setPositiveButton(android.R.string.ok, null).show());
    }

    private void addSection(List<CharSequence> labels, List<String> sources, int title, List<SummaryItem> items) {
        for (SummaryItem item : items) {
            labels.add(fragment.getString(R.string.chat_summary_line, fragment.getText(title), item.text()));
            sources.add(item.messageId());
        }
    }

    private void showStatus(int message) {
        track(builder().setMessage(message).setPositiveButton(android.R.string.ok, null).show());
    }

    private MaterialAlertDialogBuilder builder() {
        return new MaterialAlertDialogBuilder(fragment.requireContext()).setTitle(R.string.chat_summary_title);
    }

    private void track(AlertDialog dialog) {
        active = dialog;
        dialog.setOnDismissListener(ignored -> { if (active == dialog) active = null; });
    }

    void close() {
        if (active != null) active.dismiss();
        active = null;
    }
}
