package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import androidx.core.view.ViewCompat;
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
    private java.util.List<String> memberNames = java.util.Collections.emptyList();
    private final Consumer<ChatViewModel.Message> showReactions;
    private final Consumer<ChatViewModel.Message> toggleSelected;
    private java.util.Set<String> selected = java.util.Collections.emptySet();
    private final Consumer<DemoAttachment> openAttachment;
    private final Consumer<ChatViewModel.Message> openChatAttachment;
    private final java.util.function.BiConsumer<ChatViewModel.Message, Integer> votePoll;
    private final String currentUid;
    private final android.util.LruCache<String, android.graphics.Bitmap> thumbCache = new android.util.LruCache<>(16);

    MessageAdapter(Consumer<String> retry, Consumer<ChatViewModel.Message> textActions, Consumer<String> jump,
                   Consumer<ChatViewModel.Message> showReactions, Consumer<DemoAttachment> openAttachment,
                   Consumer<ChatViewModel.Message> openChatAttachment,
                   Consumer<ChatViewModel.Message> toggleSelected,
                   java.util.function.BiConsumer<ChatViewModel.Message, Integer> votePoll,
                   String currentUid) {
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
        this.votePoll = votePoll;
        this.currentUid = currentUid;
    }

    void setGroup(boolean group) {
        if (this.group == group) return;
        this.group = group;
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
    }

    void setMemberNames(java.util.List<String> names) {
        java.util.List<String> next = names == null ? java.util.Collections.emptyList() : names;
        if (java.util.Objects.equals(this.memberNames, next)) return;
        this.memberNames = next;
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
        int vertical = context.getResources().getDimensionPixelSize(R.dimen.chat_bubble_padding_vertical);
        if (system) {
            // Pill nhỏ gọn căn giữa cho tin nhắn hệ thống.
            b.chatBubble.setBackgroundResource(R.drawable.bg_chat_system_pill);
            b.chatBubble.setBackgroundTintList(null);
            b.chatBubble.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.convo_secondary));
            b.chatBubble.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
            b.chatBubble.setGravity(Gravity.CENTER);
            int sysH = context.getResources().getDimensionPixelSize(R.dimen.spacing_12);
            int sysV = Math.round(5 * context.getResources().getDisplayMetrics().density);
            b.chatBubble.setPadding(sysH, sysV, sysH, sysV);
        } else {
            b.chatBubble.setBackgroundResource(message.outgoing() ? R.drawable.bg_message_outgoing
                    : R.drawable.bg_message_incoming);
            b.chatBubble.setTextColor(MaterialColors.getColor(b.chatBubble, message.outgoing()
                    ? com.google.android.material.R.attr.colorOnPrimaryContainer
                    : com.google.android.material.R.attr.colorOnSurfaceVariant));
            b.chatBubble.setBackgroundTintList(colors == null ? null
                    : android.content.res.ColorStateList.valueOf(message.outgoing() ? colors.outgoing() : colors.incoming()));
            if (colors != null) b.chatBubble.setTextColor(colors.text());
            b.chatBubble.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f);
            b.chatBubble.setGravity(Gravity.START);
            int horizontal = context.getResources().getDimensionPixelSize(R.dimen.chat_bubble_padding_horizontal);
            b.chatBubble.setPadding(horizontal, vertical, horizontal, vertical);
        }
        if (system) b.chatBubble.setText(context.getString(R.string.chat_appearance_event, message.systemActor()));
        else if (message.unsentAt() != null) b.chatBubble.setText(R.string.chat_unsent);
        else if (message.editedAt() != null) {
            String edited = context.getString(R.string.chat_edited, message.text());
            int accent = MaterialColors.getColor(b.chatBubble, androidx.appcompat.R.attr.colorPrimary);
            b.chatBubble.setText(MentionFormatter.highlight(edited, memberNames, accent));
        } else if (message.hasAttachment()) b.chatBubble.setText(context.getString(
                "IMAGE".equals(message.type()) ? R.string.chat_image_bubble : R.string.chat_file_bubble, message.text()));
        else {
            String raw = message.text() == null ? "" : message.text();
            int accent = MaterialColors.getColor(b.chatBubble, androidx.appcompat.R.attr.colorPrimary);
            b.chatBubble.setText(MentionFormatter.highlight(raw, memberNames, accent));
        }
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
        boolean forwarded = !system && message.unsentAt() == null
                && message.forwardedFrom() != null && !message.forwardedFrom().trim().isEmpty();
        b.chatForwarded.setVisibility(forwarded ? View.VISIBLE : View.GONE);
        if (forwarded) b.chatForwarded.setText(context.getString(R.string.chat_forwarded_from, message.forwardedFrom().trim()));
        b.getRoot().setPadding(0, startsGroup ? vertical / 2 : 0, 0, vertical / 3);
        var attachment = message.attachment();
        var poll = attachment == null && !system && message.unsentAt() == null && "POLL".equals(message.type())
                ? PollParser.parse(message.pollData(), currentUid) : null;
        boolean pollCard = poll != null;
        boolean mediaCard = attachment == null && !system && !pollCard && message.isMedia();
        b.chatBubble.setVisibility(attachment == null && !mediaCard && !pollCard ? View.VISIBLE : View.GONE);
        b.chatPollCard.setVisibility(pollCard ? View.VISIBLE : View.GONE);
        b.chatMediaCard.setVisibility(mediaCard ? View.VISIBLE : View.GONE);
        boolean hasText = attachment == null && !mediaCard && !pollCard && message.text() != null && !message.text().trim().isEmpty();
        b.chatBubble.setOnLongClickListener(hasText ? v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            textActions.accept(message);
            return true;
        } : null);
        b.chatBubble.setLongClickable(hasText);
        boolean active = selected.contains(message.id());
        b.getRoot().setAlpha(active ? 0.62f : 1f);
        b.getRoot().setSelected(active);
        b.chatBubble.setOnClickListener(!selected.isEmpty() ? v -> toggleSelected.accept(message) : null);
        if (pollCard) {
            bindPollCard(b, message, poll, context);
        } else {
            b.chatPollOptions.removeAllViews();
        }
        if (mediaCard) {
            bindMediaCard(b, message, context);
            b.chatMediaCard.setOnClickListener(!selected.isEmpty() ? v -> toggleSelected.accept(message)
                    : v -> openChatAttachment.accept(message));
            b.chatMediaCard.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                textActions.accept(message);
                return true;
            });
            b.chatMediaCard.setClickable(true);
            b.chatMediaCard.setLongClickable(true);
        } else {
            b.chatMediaCard.setOnClickListener(null);
            b.chatMediaCard.setOnLongClickListener(null);
            b.chatMediaThumb.setImageDrawable(null);
            b.chatMediaThumb.setVisibility(View.GONE);
        }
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
            b.chatDelivery.setText(context.getString(R.string.chat_delivery_timestamp, time, icon));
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

    private void bindPollCard(ItemChatMessageBinding b, ChatViewModel.Message message,
            PollParser.Poll poll, android.content.Context context) {
        b.chatPollCard.setBackgroundResource(message.outgoing()
                ? R.drawable.bg_message_outgoing : R.drawable.bg_message_incoming);
        b.chatPollCard.setBackgroundTintList(colors == null ? null
                : android.content.res.ColorStateList.valueOf(message.outgoing() ? colors.outgoing() : colors.incoming()));
        int primaryText = colors != null ? colors.text() : MaterialColors.getColor(b.chatPollCard, message.outgoing()
                ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnSurfaceVariant);
        b.chatPollQuestion.setTextColor(primaryText);
        b.chatPollTotal.setTextColor(primaryText);
        b.chatPollQuestion.setText(poll.question());
        int votes = poll.totalVotes();
        b.chatPollTotal.setText(context.getResources().getQuantityString(R.plurals.poll_votes_count, votes, votes));
        b.chatPollOptions.removeAllViews();
        int minHeight = context.getResources().getDimensionPixelSize(R.dimen.touch_target_min);
        int gap = context.getResources().getDimensionPixelSize(R.dimen.spacing_8);
        for (var opt : poll.options()) {
            boolean chosen = poll.myVote() != null && poll.myVote() == opt.index();
            var row = new android.widget.LinearLayout(context);
            row.setOrientation(android.widget.LinearLayout.VERTICAL);
            row.setMinimumHeight(minHeight);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(gap, gap / 2, gap, gap / 2);
            var rowParams = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.topMargin = gap / 2;
            row.setLayoutParams(rowParams);
            row.setBackgroundResource(R.drawable.bg_attach_tile);
            row.setClickable(message.confirmed() && votePoll != null);
            row.setFocusable(true);
            var label = new android.widget.TextView(context);
            label.setTextColor(primaryText);
            label.setText(context.getString(chosen ? R.string.poll_option_selected : R.string.poll_option_row,
                    opt.label(), opt.percent()));
            var bar = new android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(opt.percent());
            row.addView(label);
            row.addView(bar);
            if (message.confirmed() && votePoll != null) {
                row.setOnClickListener(v -> votePoll.accept(message, chosen ? -1 : opt.index()));
            }
            b.chatPollOptions.addView(row);
        }
    }

    private void bindMediaCard(ItemChatMessageBinding b, ChatViewModel.Message message,
            android.content.Context context) {
        b.chatMediaCard.setBackgroundResource(message.outgoing()
                ? R.drawable.bg_message_outgoing : R.drawable.bg_message_incoming);
        b.chatMediaCard.setBackgroundTintList(colors == null ? null
                : android.content.res.ColorStateList.valueOf(message.outgoing() ? colors.outgoing() : colors.incoming()));
        int primaryText = colors != null ? colors.text() : MaterialColors.getColor(b.chatMediaCard, message.outgoing()
                ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnSurfaceVariant);
        int secondaryText = colors != null ? colors.text() : MaterialColors.getColor(b.chatMediaCard,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        b.chatMediaTitle.setTextColor(primaryText);
        b.chatMediaSubtitle.setTextColor(secondaryText);
        b.chatMediaAction.setTextColor(primaryText);
        int iconTint = MaterialColors.getColor(b.chatMediaIcon,
                com.google.android.material.R.attr.colorOnPrimaryContainer);
        b.chatMediaIcon.setImageTintList(android.content.res.ColorStateList.valueOf(iconTint));
        b.chatMediaThumb.setImageDrawable(null);
        b.chatMediaThumb.setVisibility(View.GONE);
        String type = message.type();
        int iconRes = switch (type) {
            case "IMAGE" -> R.drawable.ic_attach_image;
            case "AUDIO" -> R.drawable.ic_attach_audio;
            case "VIDEO" -> R.drawable.ic_attach_video;
            case "LOCATION" -> R.drawable.ic_attach_location;
            default -> R.drawable.ic_attach_file;
        };
        b.chatMediaIcon.setImageResource(iconRes);
        String name = message.fileName() != null && !message.fileName().trim().isEmpty()
                ? message.fileName().trim() : message.text() == null ? "" : message.text().trim();
        String title = switch (type) {
            case "AUDIO" -> context.getString(R.string.chat_audio_bubble);
            case "VIDEO" -> name.isEmpty() ? context.getString(R.string.chat_video_bubble) : name;
            case "LOCATION" -> name.isEmpty() ? context.getString(R.string.chat_location_bubble) : name;
            case "IMAGE" -> name.isEmpty() ? context.getString(R.string.chat_attach_image) : name;
            default -> name.isEmpty() ? context.getString(R.string.chat_attach_file) : name;
        };
        b.chatMediaTitle.setText(title);
        String subtitle = formatMediaMeta(context, message);
        b.chatMediaSubtitle.setText(subtitle);
        b.chatMediaSubtitle.setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        int actionRes = switch (type) {
            case "IMAGE" -> R.string.chat_media_open_image;
            case "AUDIO" -> R.string.chat_media_play_audio;
            case "VIDEO" -> R.string.chat_media_open_video;
            case "LOCATION" -> R.string.chat_media_open_map;
            default -> R.string.chat_media_open_file;
        };
        b.chatMediaAction.setText(actionRes);
        b.chatMediaThumb.setTag(null);
        if ("IMAGE".equals(type) && message.localMediaPath() != null) {
            String path = message.localMediaPath();
            b.chatMediaThumb.setTag(path);
            var cached = thumbCache.get(path);
            if (cached != null) {
                b.chatMediaThumb.setImageBitmap(cached);
                b.chatMediaThumb.setVisibility(View.VISIBLE);
            } else if (context.getApplicationContext() instanceof vn.edu.lwd7071.androidfinalproject.ChatApplication app) {
                var executors = app.container().executors();
                executors.diskIO().execute(() -> {
                    var file = new java.io.File(path);
                    if (!file.isFile()) return;
                    var options = new android.graphics.BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeFile(file.getPath(), options);
                    options.inJustDecodeBounds = false;
                    options.inSampleSize = 1;
                    while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 512) {
                        options.inSampleSize *= 2;
                    }
                    var bitmap = android.graphics.BitmapFactory.decodeFile(file.getPath(), options);
                    if (bitmap == null) return;
                    thumbCache.put(path, bitmap);
                    executors.mainThread().execute(() -> {
                        if (path.equals(b.chatMediaThumb.getTag())) {
                            b.chatMediaThumb.setImageBitmap(bitmap);
                            b.chatMediaThumb.setVisibility(View.VISIBLE);
                        }
                    });
                });
            }
        }
    }

    private static String formatMediaMeta(android.content.Context context, ChatViewModel.Message message) {
        if ("LOCATION".equals(message.type()) && message.latitude() != null && message.longitude() != null) {
            return String.format(java.util.Locale.US, "%.4f, %.4f", message.latitude(), message.longitude());
        }
        var parts = new java.util.ArrayList<String>();
        if (message.durationMs() != null && message.durationMs() > 0) {
            long totalSeconds = message.durationMs() / 1000L;
            parts.add(String.format(java.util.Locale.US, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L));
        }
        if (message.fileSize() != null && message.fileSize() > 0) {
            parts.add(android.text.format.Formatter.formatShortFileSize(context, message.fileSize()));
        }
        return String.join(" · ", parts);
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
            ViewCompat.setScreenReaderFocusable(binding.chatMediaCard, true);
            ViewCompat.setScreenReaderFocusable(binding.chatAttachment, true);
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
            var mediaParams = binding.chatMediaCard.getLayoutParams();
            if (mediaParams.width != cardWidth) {
                mediaParams.width = cardWidth;
                binding.chatMediaCard.setLayoutParams(mediaParams);
            }
            var pollParams = binding.chatPollCard.getLayoutParams();
            if (pollParams.width != cardWidth) {
                pollParams.width = cardWidth;
                binding.chatPollCard.setLayoutParams(pollParams);
            }
        }
    }
}
