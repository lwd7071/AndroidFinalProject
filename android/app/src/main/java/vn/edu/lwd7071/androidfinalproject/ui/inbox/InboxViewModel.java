package vn.edu.lwd7071.androidfinalproject.ui.inbox;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.repository.InboxRepository;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public final class InboxViewModel extends ViewModel {
    enum Folder { ALL, DIRECT, GROUP, UNREAD }

    record Screen(List<InboxItem> items, boolean loading, boolean hasCache, boolean failed,
                  boolean filtered, boolean refreshing, boolean archived) {}

    private final SavedStateHandle saved;
    private final InboxRepository repository;
    private final MediatorLiveData<Screen> screen = new MediatorLiveData<>();
    private UiState<List<InboxItem>> snapshot = new UiState.Loading<>();

    public InboxViewModel(InboxRepository repository, SavedStateHandle saved) {
        this.repository = repository;
        this.saved = saved;
        render();
        screen.addSource(repository.observeInbox(), state -> {
            snapshot = state;
            String selected = selectedConversation().getValue();
            if (state instanceof UiState.Content<List<InboxItem>> content && selected != null
                    && !containsConversation(content.data(), selected)) {
                selectConversation(null);
            }
            openPendingConversation();
            render();
        });
    }

    LiveData<Screen> screen() { return screen; }
    boolean canRefresh() { return repository.canRefresh(); }
    void refresh() { repository.refresh(); }
    String query() { return saved.contains("query") ? saved.get("query") : ""; }
    Folder folder() {
        String raw = saved.get("folder");
        if (raw != null) {
            try { return Folder.valueOf(raw); } catch (IllegalArgumentException ignored) {}
        }
        return Boolean.TRUE.equals(saved.get("unreadOnly")) ? Folder.UNREAD : Folder.ALL;
    }
    boolean unreadOnly() { return folder() == Folder.UNREAD; }
    LiveData<String> selectedConversation() { return saved.getLiveData("selectedConversation"); }
    void selectConversation(String id) { saved.set("selectedConversation", id); }

    void openConversationWhenAvailable(String id) {
        saved.set("pendingConversation", id);
        openPendingConversation();
    }

    private void openPendingConversation() {
        String id = saved.get("pendingConversation");
        // Room may deliver its updated list after the navigation result.
        if (id != null && snapshot instanceof UiState.Content<List<InboxItem>> content
                && containsConversation(content.data(), id)) {
            saved.remove("pendingConversation");
            selectConversation(id);
        }
    }

    private static boolean containsConversation(List<InboxItem> items, String id) {
        return items.stream().anyMatch(room -> id.equals(room.conversationId()));
    }

    boolean archived() { return Boolean.TRUE.equals(saved.get("archived")); }

    void toggleArchived() {
        saved.set("archived", !archived());
        render();
    }

    void setQuery(String query) {
        saved.set("query", query);
        render();
    }

    void setFolder(Folder folder) {
        Folder target = folder == null ? Folder.ALL : folder;
        saved.set("folder", target.name());
        saved.set("unreadOnly", target == Folder.UNREAD);
        render();
    }

    void setUnreadOnly(boolean unreadOnly) {
        setFolder(unreadOnly ? Folder.UNREAD : Folder.ALL);
    }

    private void render() {
        List<InboxItem> rows = null;
        if (snapshot instanceof UiState.Content<List<InboxItem>> content) rows = content.data();
        if (snapshot instanceof UiState.Stale<List<InboxItem>> stale) rows = stale.data();
        if (snapshot instanceof UiState.Refreshing<List<InboxItem>> refreshing) rows = refreshing.data();
        if (rows != null) rows = rows.stream().filter(row -> row.archived() == archived()).collect(Collectors.toList());
        String query = query();
        Folder active = folder();
        screen.setValue(new Screen(rows == null ? java.util.Collections.emptyList()
                : filter(rows, query, active), snapshot instanceof UiState.Loading<?>,
                rows != null, snapshot instanceof UiState.Error<?> || snapshot instanceof UiState.Stale<?>,
                active != Folder.ALL || !query.trim().isEmpty(), snapshot instanceof UiState.Refreshing<?>, archived()));
    }

    static List<InboxItem> filter(List<InboxItem> items, String query, boolean unreadOnly) {
        return filter(items, query, unreadOnly ? Folder.UNREAD : Folder.ALL);
    }

    static List<InboxItem> filter(List<InboxItem> items, String query, Folder folder) {
        String needle = normalize(query.trim());
        Folder target = folder == null ? Folder.ALL : folder;
        return items.stream().filter(row -> matchesFolder(row, target)
                && (normalize(row.title()).contains(needle) || normalize(row.preview()).contains(needle)))
                .collect(Collectors.toList());
    }

    private static boolean matchesFolder(InboxItem row, Folder folder) {
        return switch (folder) {
            case ALL -> true;
            case DIRECT -> !row.isGroup();
            case GROUP -> row.isGroup();
            case UNREAD -> row.unreadCount() > 0;
        };
    }

    private static String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
    }
}
