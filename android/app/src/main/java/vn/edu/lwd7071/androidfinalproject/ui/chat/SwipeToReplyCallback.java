package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.color.MaterialColors;
import java.util.function.Consumer;
import vn.edu.lwd7071.androidfinalproject.R;

/** Swipe-right gesture on confirmed chat messages to trigger quick reply without dismissing rows. */
final class SwipeToReplyCallback extends ItemTouchHelper.SimpleCallback {
    private final MessageAdapter adapter;
    private final Consumer<ChatViewModel.Message> onReply;
    private final float maxShiftPx;
    private final float triggerPx;
    private final int iconSizePx;
    private final Drawable replyIcon;
    private boolean triggered;

    SwipeToReplyCallback(Context context, MessageAdapter adapter, Consumer<ChatViewModel.Message> onReply) {
        super(0, ItemTouchHelper.RIGHT);
        this.adapter = adapter;
        this.onReply = onReply;
        float density = context.getResources().getDisplayMetrics().density;
        this.maxShiftPx = 72f * density;
        this.triggerPx = 48f * density;
        this.iconSizePx = Math.round(24f * density);
        Drawable raw = AppCompatResources.getDrawable(context, R.drawable.ic_chat_reply);
        this.replyIcon = raw == null ? null : DrawableCompat.wrap(raw.mutate());
    }

    static boolean canReply(@Nullable ChatViewModel.Message message) {
        return message != null && message.confirmed() && message.unsentAt() == null && message.systemActor() == null;
    }

    @Override public int getSwipeDirs(@NonNull RecyclerView recyclerView,
            @NonNull RecyclerView.ViewHolder viewHolder) {
        int pos = viewHolder.getBindingAdapterPosition();
        if (pos == RecyclerView.NO_POSITION || pos >= adapter.getItemCount()) return 0;
        return canReply(adapter.getCurrentList().get(pos)) ? ItemTouchHelper.RIGHT : 0;
    }

    @Override public boolean onMove(@NonNull RecyclerView recyclerView,
            @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
        return false;
    }

    @Override public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
        // Handled smoothly in onChildDraw + clearView; never remove row.
    }

    @Override public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder viewHolder) {
        return Float.MAX_VALUE;
    }

    @Override public float getSwipeEscapeVelocity(float defaultValue) {
        return Float.MAX_VALUE;
    }

    @Override public void onChildDraw(@NonNull Canvas canvas, @NonNull RecyclerView recyclerView,
            @NonNull RecyclerView.ViewHolder viewHolder, float dX, float dY, int actionState,
            boolean isCurrentlyActive) {
        if (actionState != ItemTouchHelper.ACTION_STATE_SWIPE) return;
        float clamped = Math.max(0f, Math.min(dX, maxShiftPx));
        View itemView = viewHolder.itemView;
        itemView.setTranslationX(clamped);

        if (isCurrentlyActive && clamped >= triggerPx && !triggered) {
            triggered = true;
            itemView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            int pos = viewHolder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < adapter.getItemCount()) {
                var message = adapter.getCurrentList().get(pos);
                if (canReply(message)) onReply.accept(message);
            }
        }
        if (clamped == 0f) triggered = false;

        if (replyIcon != null && clamped > 8f) {
            int tint = MaterialColors.getColor(itemView, androidx.appcompat.R.attr.colorPrimary);
            DrawableCompat.setTint(replyIcon, tint);
            float progress = Math.min(1f, clamped / triggerPx);
            replyIcon.setAlpha(Math.round(progress * 255));
            int left = itemView.getLeft() + Math.round((clamped - iconSizePx) / 2f);
            int top = itemView.getTop() + (itemView.getHeight() - iconSizePx) / 2;
            replyIcon.setBounds(left, top, left + iconSizePx, top + iconSizePx);
            replyIcon.draw(canvas);
        }
    }

    @Override public void clearView(@NonNull RecyclerView recyclerView,
            @NonNull RecyclerView.ViewHolder viewHolder) {
        super.clearView(recyclerView, viewHolder);
        viewHolder.itemView.setTranslationX(0f);
        triggered = false;
    }
}
