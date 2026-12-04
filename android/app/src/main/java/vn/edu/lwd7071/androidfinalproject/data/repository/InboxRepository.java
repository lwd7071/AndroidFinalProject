package vn.edu.lwd7071.androidfinalproject.data.repository;

import androidx.lifecycle.LiveData;
import java.util.List;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public interface InboxRepository {
    LiveData<UiState<List<InboxItem>>> observeInbox();
    default boolean canRefresh() { return false; }
    default void refresh() {}
}
