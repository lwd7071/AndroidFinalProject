package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import java.util.function.Consumer;
import com.google.android.material.color.MaterialColors;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.ItemChatMessageBinding;

final class MessageAdapter extends ListAdapter<ChatViewModel.Message, MessageAdapter.Holder> {
    private final Consumer<String> retry;

    MessageAdapter(Consumer<String> retry) {
        super(new DiffUtil.ItemCallback<>() {
            @Override public boolean areItemsTheSame(@NonNull ChatViewModel.Message a,
                    @NonNull ChatViewModel.Message b) { return a.id().equals(b.id()); }
            @Override public boolean areContentsTheSame(@NonNull ChatViewModel.Message a,
                    @NonNull ChatViewModel.Message b) { return a.equals(b); }
        });
        this.retry = retry;
    }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(ItemChatMessageBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        var message = getItem(position);
        var b = holder.binding;
        var context = b.getRoot().getContext();
        int side = message.outgoing() ? Gravity.END : Gravity.START;
        b.getRoot().setGravity(side);
        b.chatBubble.setBackgroundResource(message.outgoing() ? R.drawable.bg_message_outgoing
                : R.drawable.bg_message_incoming);
        b.chatBubble.setTextColor(MaterialColors.getColor(b.chatBubble, message.outgoing()
                ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnSurfaceVariant));
        int horizontal = context.getResources().getDimensionPixelSize(R.dimen.chat_bubble_padding_horizontal);
        int vertical = context.getResources().getDimensionPixelSize(R.dimen.chat_bubble_padding_vertical);
        b.chatBubble.setPadding(horizontal, vertical, horizontal, vertical);
        b.chatBubble.setText(message.text());
        b.chatBubble.setMaxWidth((int) (context.getResources().getDisplayMetrics().widthPixels * .8f));
        b.chatDelivery.setVisibility(message.outgoing() ? View.VISIBLE : View.GONE);
        b.chatDelivery.setText(switch (message.status()) {
            case SENDING -> R.string.chat_sending;
            case SENT -> R.string.chat_sent;
            case FAILED -> R.string.chat_failed_retry;
        });
        b.chatDelivery.setTextColor(MaterialColors.getColor(b.chatDelivery,
                message.status() == ChatViewModel.Status.FAILED
                        ? android.R.attr.colorError
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
        b.chatDelivery.setClickable(message.status() == ChatViewModel.Status.FAILED);
        b.chatDelivery.setOnClickListener(message.status() == ChatViewModel.Status.FAILED
                ? v -> retry.accept(message.id()) : null);
        b.chatDelivery.setContentDescription(message.outgoing()
                ? b.chatDelivery.getText() : null);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemChatMessageBinding binding;
        Holder(ItemChatMessageBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
