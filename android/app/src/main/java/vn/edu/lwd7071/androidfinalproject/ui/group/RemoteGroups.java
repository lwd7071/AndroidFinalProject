package vn.edu.lwd7071.androidfinalproject.ui.group;

import com.google.firebase.auth.FirebaseAuth;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.remote.ConversationApi;

public final class RemoteGroups implements GroupActions {
    private final ChatDatabase db;
    private final ConversationApi api;

    RemoteGroups(ChatDatabase db, FirebaseAuth auth) {
        this.db = db;
        api = new ConversationApi(auth, BuildConfig.MESSAGE_API_BASE_URL, BuildConfig.PHASE2_LOCAL_API, "groups");
    }

    @Override public List<Person> contacts(String groupId) {
        var excluded = new HashSet<String>();
        if (groupId != null) for (var member : group(groupId).members()) excluded.add(member.id());
        var people = new ArrayList<Person>();
        for (var row : db.contacts().list()) {
            var user = row.user();
            if (!excluded.contains(user.uid())) people.add(new Person(user.uid(), user.displayName(), false, false));
        }
        return people;
    }

    @Override public Group group(String id) {
        try {
            var result = request(id, "get", null, null, null);
            var members = result.getJSONArray("members");
            var people = new ArrayList<Person>();
            for (int i = 0; i < members.length(); i++) {
                var row = members.getJSONObject(i);
                people.add(new Person(row.getString("id"), row.getString("name"),
                        row.getBoolean("admin"), row.getBoolean("self")));
            }
            return new Group(result.getString("name"), people, result.getBoolean("admin"));
        } catch (JSONException invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    @Override public String create(String id, String name, Set<String> members) {
        request(id, "create", name, members, null);
        return id;
    }

    @Override public void add(String id, Set<String> members) { request(id, "add", null, members, null); }
    @Override public void rename(String id, String name) { request(id, "rename", name, null, null); }
    @Override public void remove(String id, String member) { request(id, "remove", null, null, member); }
    @Override public void leave(String id) { request(id, "leave", null, null, null); }
    @Override public void promote(String id, String member) { request(id, "promote", null, null, member); }

    @Override public String inviteCode(String id) {
        try { return request(id, "invite", null, null, null).getString("inviteCode"); }
        catch (JSONException invalid) { throw new IllegalStateException(invalid); }
    }

    @Override public String revokeInvite(String id) {
        try { return request(id, "revokeInvite", null, null, null).getString("inviteCode"); }
        catch (JSONException invalid) { throw new IllegalStateException(invalid); }
    }

    public static String joinByCode(FirebaseAuth auth, String code) {
        var api = new ConversationApi(auth, BuildConfig.MESSAGE_API_BASE_URL, BuildConfig.PHASE2_LOCAL_API, "groups");
        try {
            var body = new JSONObject().put("action", "join").put("code", code.trim().toUpperCase(java.util.Locale.US));
            return api.post(body).getString("id");
        } catch (Exception error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException(error);
        }
    }

    private JSONObject request(String id, String action, String title, Set<String> members, String member) {
        try {
            var body = new JSONObject().put("id", id).put("action", action).put("title", title).put("member", member);
            if (members != null) body.put("members", new JSONArray(members));
            return api.post(body);
        } catch (Exception error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException(error);
        }
    }
}
