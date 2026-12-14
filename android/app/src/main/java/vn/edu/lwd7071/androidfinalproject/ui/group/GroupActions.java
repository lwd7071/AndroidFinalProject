package vn.edu.lwd7071.androidfinalproject.ui.group;

import java.util.List;
import java.util.Set;

interface GroupActions {
    record Person(String id, String name, boolean admin, boolean self) {}
    record Group(String name, List<Person> members, boolean admin) {}

    List<Person> contacts(String groupId);
    Group group(String id);
    String create(String id, String name, Set<String> members);
    void add(String id, Set<String> members);
    void rename(String id, String name);
    void remove(String id, String member);
    void leave(String id);
    void promote(String id, String member);
    default String inviteCode(String id) { throw new UnsupportedOperationException(); }
    default String revokeInvite(String id) { throw new UnsupportedOperationException(); }
}
