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

    private final Consumer<ChatViewModel.Message> textActions;
    private final Consumer<String> jump;
    private ChatAppearanceColors colors;
    private String unreadMarkerId;
    private boolean group;
    private final Consumer<ChatViewModel.Message> showReactions;
    private final Consumer<ChatViewModel.Message> toggleSelected;
    private java.util.Set<String> selected = java.util.Collections.emptySet();
    private final Consumer<DemoAttachment> openAttachment;
    private final Consumer<ChatViewModel.Message> openChatAttachment;

    MessageAdapter(Consumer<String> retry, Consumer<ChatViewModel.Message> textActions, Consumer<String> jump,
                   Consumer<ChatViewModel.Message> showReactions, Consumer<DemoAttachment> openAttachment,
                   Consumer<ChatViewModel.Message> openChatAttachment,
                   Consumer<ChatViewModel.Message> toggleSelected) {
        super(new DiffUtil.ItemCallback<>() {
            @Override public boolean areItemsTheSame(@NonNull ChatViewModel.Message a,
                    @NonNull ChatViewModel.Message b) { return a.id().equals(b.id()); }
            @Override public boolean areContentsTheSame(@NonNull ChatViewModel.Message a,
                    @NonNull ChatViewModel.Message b) { return a.equals(b); }
        });
        this.retry = retry;
        this.textActions = textActions;
        this.jump = jump;
        this.showReactions = showReactions;
        this.toggleSelected = toggleSelected;
        this.openAttachment = openAttachment;
        this.openChatAttachment = openChatAttachment;
    }

    void setGroup(boolean group) {
        if (this.group == group) return;
        this.group = group;
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
    }

    void setUnreadMarker(String id) {
        if (java.util.Objects.equals(unreadMarkerId, id)) return;
        unreadMarkerId = id;
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
    }

    void select(java.util.Set<String> ids) {
        selected = new java.util.HashSet<>(ids);
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
    }

    void setAppearance(ChatAppearanceColors colors) {
        if (java.util.Objects.equals(this.colors, colors)) return;
        this.colors = colors;
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
    }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(ItemChatMessageBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        var message = getItem(position);
        var b = holder.binding;
        var context = b.getRoot().getContext();
        boolean system = message.systemActor() != null;
        long timeOfMessage = message.createdAt();
        boolean newDay = timeOfMessage > 0 && (position == 0
                || !sameDay(getItem(position - 1).createdAt(), timeOfMessage));
        b.chatDay.setVisibility(newDay ? View.VISIBLE : View.GONE);
        if (newDay) b.chatDay.setText(android.text.format.DateUtils.formatDateTime(context, timeOfMessage,
                android.text.format.DateUtils.FORMAT_SHOW_DATE));
        int side = system ? Gravity.CENTER_HORIZONTAL : message.outgoing() ? Gravity.END : Gravity.START;
        b.getRoot().setGravity(side);
        b.chatBubble.setBackgroundResource(message.outgoing() ? R.drawable.bg_message_outgoing
                : R.drawable.bg_message_incoming);
        b.chatBubble.setTextColor(MaterialColors.getColor(b.chatBubble, message.outgoing()
                ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnSurfaceVariant));
        b.chatBubble.setBackgroundTintList(colors == null || system ? null
                : android.content.res.ColorStateList.valueOf(message.outgoing() ? colors.outgoing() : colors.incoming()));
        if (colors != null && !system) b.chatBubble.setTextColor(colors.text());
        int horizontal = context.getResources().getDimensionPixelSize(R.dimen.chat_bubble_padding_horizontal);
        int vertical = context.getResources().getDimensionPixelSize(R.dimen.chat_bubble_padding_vertical);
        b.chatBubble.setPadding(horizontal, vertical, horizontal, vertical);
        if (system) b.chatBubble.setText(context.getString(R.string.chat_appearance_event, message.systemActor()));
        else if (message.unsentAt() != null) b.chatBubble.setText(R.string.chat_unsent);
        else if (message.editedAt() != null) b.chatBubble.setText(context.getString(R.string.chat_edited, message.text()));
        else if (message.hasAttachment()) b.chatBubble.setText(context.getString(
                "IMAGE".equals(message.type()) ? R.string.chat_image_bubble : R.string.chat_file_bubble, message.text()));
        else b.chatBubble.setText(message.text());
        b.chatQuote.setVisibility(message.replyToId() == null ? View.GONE : View.VISIBLE);
        if (message.replyToId() != null) {
            b.chatQuote.setText(message.quoteUnsent() ? context.getString(R.string.chat_unsent)
                    : message.quoteText() == null ? context.getString(R.string.chat_reply_open)
                    : context.getString(R.string.chat_reply_preview, message.quoteText()));
        }
        b.chatQuote.setOnClickListener(message.replyToId() != null && !message.quoteUnsent()
                ? v -> jump.accept(message.replyToId()) : null);
        b.chatUnread.setVisibility(message.id().equals(unreadMarkerId) ? View.VISIBLE : View.GONE);
        var previous = position > 0 ? getItem(position - 1) : null;
        boolean startsGroup = newDay || previous == null || previous.outgoing() != message.outgoing()
                || !java.util.Objects.equals(previous.senderName(), message.senderName())
                || timeOfMessage - previous.createdAt() > 120_000L
                || previous.systemActor() != null || message.id().equals(unreadMarkerId);
        boolean showName = group && startsGroup && !system && !message.outgoing()
                && message.senderName() != null && !message.senderName().isEmpty();
        b.chatSender.setVisibility(showName ? View.VISIBLE : View.GONE);
        if (showName) b.chatSender.setText(message.senderName());
        b.getRoot().setPadding(0, startsGroup ? vertical / 2 : 0, 0, vertical / 3);
        var attachment = message.attachment();
        b.chatBubble.setVisibility(attachment == null ? View.VISIBLE : View.GONE);
        boolean hasText = attachment == null && message.text() != null && !message.text().trim().isEmpty();
        b.chatBubble.setOnLongClickListener(hasText ? v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            textActions.accept(message);
            return true;
        } : null);
        b.chatBubble.setLongClickable(hasText);
        boolean active = selected.contains(message.id());
        b.getRoot().setAlpha(active ? 0.62f : 1f);
        b.getRoot().setSelected(active);
        b.chatBubble.setOnClickListener(!selected.isEmpty() ? v -> toggleSelected.accept(message)
                : message.hasAttachment() && message.confirmed() ? v -> openChatAttachment.accept(message) : null);
        b.chatAttachment.setVisibility(attachment == null ? View.GONE : View.VISIBLE);
        b.chatAttachment.setOnClickListener(attachment == null ? null : v -> openAttachment.accept(attachment));
        b.chatAttachment.setClickable(attachment != null);
        if (attachment != null) {
            b.chatAttachment.setBackgroundResource(R.drawable.bg_message_incoming);
            b.chatAttachmentTitle.setText(attachment.title);
            b.chatAttachmentDetail.setText(attachment.detail);
            b.chatAttachmentImage.setImageResource(attachment.image);
            b.chatAttachmentImage.setVisibility(attachment.image == 0 ? View.GONE : View.VISIBLE);
        }
        var counts = new java.util.TreeMap<String, Integer>();
        if (message.reactions() != null) {
            try {
                var data = new org.json.JSONObject(message.reactions());
                for (var keys = data.keys(); keys.hasNext();) {
                    String emoji = data.optString(keys.next());
                    if (!emoji.isEmpty()) counts.merge(emoji, 1, Integer::sum);
                }
            } catch (org.json.JSONException ignored) { }
        }
        b.chatReactions.setVisibility(counts.isEmpty() ? View.GONE : View.VISIBLE);
        b.chatReactions.setText(String.join("  ", counts.entrySet().stream()
                .map(entry -> entry.getKey() + " " + entry.getValue())
                .collect(java.util.stream.Collectors.toList())));
        b.chatReactions.setOnClickListener(counts.isEmpty() ? null : v -> showReactions.accept(message));
        holder.limitBubbleWidth(b.getRoot().getWidth());
        b.chatDelivery.setVisibility(message.outgoing() && !system ? View.VISIBLE : View.GONE);
        Integer rejection = message.rejectionHttpStatus();
        boolean canRetry = message.status() == ChatViewModel.Status.FAILED && rejection == null;
        b.chatDelivery.setMinHeight(context.getResources().getDimensionPixelSize(canRetry
                ? R.dimen.touch_target_min : R.dimen.chat_status_min_height));
        b.chatDelivery.setText(switch (message.status()) {
            case PENDING -> R.string.chat_pending;
            case SENDING -> R.string.chat_sending;
            case DELIVERED -> R.string.chat_delivered;
            case READ -> R.string.chat_read;
            case SENT -> R.string.chat_sent;
            case FAILED -> rejection == null ? R.string.chat_failed_retry : switch (rejection) {
                case 400 -> R.string.chat_failed_invalid_payload;
                case 401 -> R.string.chat_failed_authentication;
                case 403 -> R.string.chat_failed_not_participant;
                case 409 -> R.string.chat_failed_id_conflict;
                default -> R.string.chat_failed_rejected;
            };
        });
        b.chatDelivery.setTextColor(MaterialColors.getColor(b.chatDelivery,
                message.status() == ChatViewModel.Status.FAILED
                        ? android.R.attr.colorError
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
        b.chatBubble.setBackgroundTintList(colors == null || system ? null
                : android.content.res.ColorStateList.valueOf(message.outgoing() ? colors.outgoing() : colors.incoming()));
        if (colors != null && !system) b.chatBubble.setTextColor(colors.text());
        CharSequence deliveryLabel = b.chatDelivery.getText();
        if (message.createdAt() > 0 && message.confirmed() && !system && message.outgoing()
                && (message.status() == ChatViewModel.Status.READ || message.status() == ChatViewModel.Status.DELIVERED
                    || message.status() == ChatViewModel.Status.SENT)) {
            String time = android.text.format.DateFormat.getTimeFormat(context).format(message.createdAt());
            String icon = message.status() == ChatViewModel.Status.SENT ? "✓" : "✓✓";
            b.chatDelivery.setText(time + "  " + icon);
            if (message.status() == ChatViewModel.Status.READ) {
                b.chatDelivery.setTextColor(MaterialColors.getColor(b.chatDelivery,
                        androidx.appcompat.R.attr.colorPrimary));
            }
            deliveryLabel = time + ", " + deliveryLabel;
        }
        b.chatDelivery.setOnClickListener(canRetry ? v -> retry.accept(message.id())
                : message.expectedReaders() > 0 ? v -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                        .setTitle(context.getString(R.string.chat_read_count, message.readers().size(), message.expectedReaders()))
                        .setMessage(String.join("\n", message.readers()))
                        .setPositiveButton(android.R.string.ok, null).show() : null);
        b.chatDelivery.setClickable(canRetry || message.expectedReaders() > 0);
        b.chatDelivery.setContentDescription(message.outgoing()
                ? deliveryLabel : null);
    }

    private static boolean sameDay(long left, long right) {
        var zone = java.time.ZoneId.systemDefault();
        return java.time.Instant.ofEpochMilli(left).atZone(zone).toLocalDate()
                .equals(java.time.Instant.ofEpochMilli(right).atZone(zone).toLocalDate());
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemChatMessageBinding binding;
        Holder(ItemChatMessageBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            binding.getRoot().addOnLayoutChangeListener((view, left, top, right, bottom,
                    oldLeft, oldTop, oldRight, oldBottom) -> limitBubbleWidth(right - left));
        }

        private void limitBubbleWidth(int width) {
            int max = width * 4 / 5;
            if (max <= 0) return;
            if (binding.chatBubble.getMaxWidth() != max) binding.chatBubble.setMaxWidth(max);
            int cardWidth = Math.min(max, binding.getRoot().getResources()
                    .getDimensionPixelSize(R.dimen.chat_attachment_max_width));
            var params = binding.chatAttachment.getLayoutParams();
            if (params.width != cardWidth) {
                params.width = cardWidth;
                binding.chatAttachment.setLayoutParams(params);
            }
        }
    }
}
