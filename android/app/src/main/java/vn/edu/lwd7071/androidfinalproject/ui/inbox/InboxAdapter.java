package vn.edu.lwd7071.androidfinalproject.ui.inbox;

import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import java.util.function.Consumer;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.ItemInboxBinding;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

final class InboxAdapter extends ListAdapter<InboxItem, InboxAdapter.Holder> {
    private final Consumer<String> onClick;

    InboxAdapter(Consumer<String> onClick) {
        super(new DiffUtil.ItemCallback<>() {
            @Override public boolean areItemsTheSame(@NonNull InboxItem a, @NonNull InboxItem b) {
                return a.conversationId().equals(b.conversationId());
            }
            @Override public boolean areContentsTheSame(@NonNull InboxItem a, @NonNull InboxItem b) {
                return a.equals(b);
            }
        });
        this.onClick = onClick;
    }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemInboxBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        InboxItem item = getItem(position);
        var b = holder.binding;
        var context = b.getRoot().getContext();
        String title = item.title() == null || item.title().trim().isEmpty()
                ? context.getString(R.string.inbox_unknown_title) : item.title();
        String avatarName = title.trim();
        b.inboxTitle.setText(title);
        b.inboxAvatar.setText(avatarName.substring(0, avatarName.offsetByCodePoints(0, 1)));
        b.inboxPreview.setText(item.preview() == null ? context.getString(R.string.inbox_no_preview)
                : item.senderName() == null ? item.preview()
                : context.getString(R.string.inbox_sender_preview, item.senderName(), item.preview()));
        b.inboxTime.setText(item.lastMessageAt() <= 0 ? "" : DateUtils.formatDateTime(context,
                item.lastMessageAt(), DateUtils.isToday(item.lastMessageAt())
                        ? DateUtils.FORMAT_SHOW_TIME : DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH));
        b.inboxCount.setVisibility(item.unreadCount() > 0 ? android.view.View.VISIBLE : android.view.View.GONE);
        b.inboxCount.setText(java.text.NumberFormat.getIntegerInstance().format(item.unreadCount()));
        b.inboxCount.setContentDescription(context.getResources().getQuantityString(
                R.plurals.inbox_unread_count, item.unreadCount(), item.unreadCount()));
        b.getRoot().setOnClickListener(view -> onClick.accept(item.conversationId()));
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemInboxBinding binding;
        Holder(ItemInboxBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
