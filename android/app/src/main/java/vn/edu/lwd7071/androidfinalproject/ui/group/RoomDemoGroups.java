package vn.edu.lwd7071.androidfinalproject.ui.group;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationMemberEntity;

final class RoomDemoGroups implements GroupActions {
    private static final String SELF = "demo-self";
    private final ChatDatabase db;
    private final String selfName;

    RoomDemoGroups(ChatDatabase db, String selfName) {
        this.db = db;
        this.selfName = selfName;
    }

    @Override public List<Person> contacts(String groupId) {
        var excluded = new HashSet<String>();
        if (groupId != null) for (var member : group(groupId).members()) excluded.add(member.id());
        var contacts = new ArrayList<Person>();
        for (var row : db.contacts().list()) {
            var user = row.user();
            if (!excluded.contains(user.uid())) contacts.add(new Person(user.uid(), user.displayName(), false, false));
        }
        return contacts;
    }

    @Override public Group group(String id) {
        var conversation = db.conversations().find(id);
        if (conversation == null || !"GROUP".equals(conversation.type())) throw new IllegalStateException();
        var people = new ArrayList<Person>();
        boolean member = false;
        boolean admin = false;
        for (var row : db.conversations().members(id)) {
            boolean self = SELF.equals(row.userId());
            boolean isAdmin = "ADMIN".equals(row.role());
            people.add(new Person(row.userId(), row.displayName(), isAdmin, self));
            if (self) {
                member = true;
                admin = isAdmin;
            }
        }
        if (!member) throw new IllegalStateException();
        return new Group(conversation.title(), people, admin);
    }

    @Override public String create(String id, String name, Set<String> members) {
        String title = validName(name);
        if (members.size() < 2) throw new IllegalArgumentException();
        db.runInTransaction(() -> {
            if (db.conversations().insertIfAbsent(new ConversationEntity(id, "GROUP", title,
                    null, null, null, null, null, 0, null, 0, false)) == -1) return;
            db.conversations().upsertMember(new ConversationMemberEntity(id, SELF, "ADMIN", selfName, null));
            add(id, members);
        });
        return id;
    }

    @Override public void add(String id, Set<String> members) {
        db.runInTransaction(() -> {
            requireAdmin(id);
            var allowed = new HashSet<String>();
            for (var person : contacts(id)) allowed.add(person.id());
            if (!allowed.containsAll(members)) throw new IllegalArgumentException();
            for (String uid : members) {
                var user = db.users().find(uid);
                db.conversations().upsertMember(new ConversationMemberEntity(id, uid, "MEMBER",
                        user.displayName(), user.avatarUrl()));
            }
        });
    }

    @Override public void rename(String id, String name) {
        db.runInTransaction(() -> {
            requireAdmin(id);
            db.conversations().renameGroup(id, validName(name));
        });
    }

    @Override public void remove(String id, String member) {
        db.runInTransaction(() -> {
            requireAdmin(id);
            if (SELF.equals(member)) throw new IllegalArgumentException();
            db.conversations().removeMember(id, member);
        });
    }

    @Override public void leave(String id) {
        db.runInTransaction(() -> {
            group(id);
            db.conversations().delete(id);
        });
    }

    @Override public void promote(String id, String member) {
        db.runInTransaction(() -> {
            requireAdmin(id);
            for (var row : db.conversations().members(id)) {
                if (row.userId().equals(member)) {
                    db.conversations().upsertMember(new ConversationMemberEntity(id, member, "ADMIN",
                            row.displayName(), row.avatarUrl()));
                    return;
                }
            }
            throw new IllegalArgumentException();
        });
    }

    private void requireAdmin(String id) {
        if (!group(id).admin()) throw new IllegalStateException();
    }

    private static String validName(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException();
        return trimmed;
    }
}
