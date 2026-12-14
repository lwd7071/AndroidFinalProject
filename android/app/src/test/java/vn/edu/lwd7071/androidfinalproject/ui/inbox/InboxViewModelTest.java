package vn.edu.lwd7071.androidfinalproject.ui.inbox;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;
import vn.edu.lwd7071.androidfinalproject.model.InboxItem;

public final class InboxViewModelTest {
    private final InboxItem unread = new InboxItem("u", "Đội Android", "Lịch hẹn", "An", 3, 2);
    private final InboxItem read = new InboxItem("r", "Mai", "Lịch họp", null, 2, 0);
    private final InboxItem untitled = new InboxItem("n", null, null, null, 0, 0);
    private final List<InboxItem> ordered = List.of(unread, read, untitled);

    @Test public void blankSearchKeepsRoomOrderAndNullRows() {
        assertEquals(ordered, InboxViewModel.filter(ordered, "  ", false));
    }

    @Test public void searchNormalizesVietnameseWithoutDroppingAccents() {
        assertEquals(List.of(unread), InboxViewModel.filter(ordered, "  ĐỘI  ", false));
        assertEquals(List.of(), InboxViewModel.filter(ordered, "đoi", false));
    }

    @Test public void searchesPreviewAndCombinesWithUnreadFilter() {
        assertEquals(List.of(unread, read), InboxViewModel.filter(ordered, "LỊCH", false));
        assertEquals(List.of(unread), InboxViewModel.filter(ordered, "LỊCH", true));
        assertEquals(List.of(), InboxViewModel.filter(ordered, "Mai", true));
    }

    @Test public void filtersByDirectAndGroupChatFolders() {
        assertEquals(List.of(unread), InboxViewModel.filter(ordered, "", InboxViewModel.Folder.GROUP));
        assertEquals(List.of(read, untitled), InboxViewModel.filter(ordered, "", InboxViewModel.Folder.DIRECT));
        assertEquals(List.of(read), InboxViewModel.filter(ordered, "Mai", InboxViewModel.Folder.DIRECT));
        assertEquals(List.of(), InboxViewModel.filter(ordered, "Mai", InboxViewModel.Folder.GROUP));
    }
}
