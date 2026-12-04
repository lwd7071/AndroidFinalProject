package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.content.Context;
import android.util.Log;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.Transformations;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.AppExecutors;
import vn.edu.lwd7071.androidfinalproject.core.NetworkMonitor;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatDatabase;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ChatSyncState;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.UserEntity;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote;
import vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position;
import vn.edu.lwd7071.androidfinalproject.data.remote.MessageApi;
import vn.edu.lwd7071.androidfinalproject.data.worker.OutboxDelivery;
import vn.edu.lwd7071.androidfinalproject.data.worker.OutboxQueue;
import vn.edu.lwd7071.androidfinalproject.data.worker.WorkScheduler;
import vn.edu.lwd7071.androidfinalproject.model.User;

public final class ChatRepository implements ConversationRepository, MessageRepository {
    public enum Refresh { IDLE, REFRESHING, FAILED }

    private record Session(FirebaseUser user) {
        String uid() { return user.getUid(); }
    }
    private record Pending(MessageEntity message, ConversationEntity room) {}

    private final ChatDatabase db;
    private final FirebaseAuth auth;
    private final ChatRemote remote;
    private final MessageApi api;
    private final OutboxQueue work;
    private final Executor disk;
    private final Executor main;
    // Serialize catch-up, pagination and read-marker requests without blocking Room writers.
    private final Executor sync = Executors.newSingleThreadExecutor();
    private final MutableLiveData<Refresh> refresh = new MutableLiveData<>(Refresh.IDLE);
    private final List<ResultCallback<Void>> queuedRefresh = new ArrayList<>();
    private volatile Session session;
    private ListenerRegistration roomsListener;
    private Session syncing;
    private boolean syncAgain;

    public ChatRepository(Context context, FirebaseAuth auth, ChatRemote remote, ChatDatabase db,
            AppExecutors executors, MessageApi api) {
        this(auth, remote, db, executors, api, new WorkScheduler(context));
        new NetworkMonitor(context, () -> main.execute(() -> {
            if (session != null) syncAll(null);
        }));
    }

    ChatRepository(FirebaseAuth auth, ChatRemote remote, ChatDatabase db, AppExecutors executors,
            MessageApi api, OutboxQueue work) {
        this.auth = auth;
        this.remote = remote;
        this.db = db;
        this.api = api;
        disk = executors.diskIO();
        main = executors.mainThread();
        this.work = work;
    }

    public void setSession(FirebaseUser user) {
        Session before = session;
        if (before != null && user != null && before.uid().equals(user.getUid())) return;
        session = user == null ? null : new Session(user);
        if (roomsListener != null) roomsListener.remove();
        roomsListener = null;
        syncing = null;
        syncAgain = false;
        var abandoned = new ArrayList<>(queuedRefresh);
        queuedRefresh.clear();
        for (var callback : abandoned) reply(callback, failure("SESSION_CHANGED"));
        refresh.setValue(Refresh.IDLE);
        if (before != null) work.cancel(before.uid());

        Session owner = session;
        if (owner == null) return;
        roomsListener = remote.watchRooms(owner.uid(), () -> {
            if (current(owner)) syncAll(null);
        });
        disk.execute(() -> {
            if (!current(owner) || !api.configured()) return;
            for (MessageEntity row : db.messages().pending(owner.uid())) {
                if (!current(owner)) return;
                schedule(owner, row.clientId());
            }
        });
        syncAll(null);
    }

    public LiveData<Refresh> refreshState() { return refresh; }
    public boolean canDeliver() { return api.configured(); }
    public boolean hasSession() { return current(session); }

    private boolean current(Session owner) {
        FirebaseUser active = auth.getCurrentUser();
        return owner != null && owner == session && active != null && owner.uid().equals(active.getUid());
    }

    static String directId(String first, String second) {
        return first.compareTo(second) < 0 ? "direct_" + first + "_" + second : "direct_" + second + "_" + first;
    }

    @Override public void getOrCreateDirectConversation(User peer, ResultCallback<String> callback) {
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner)) {
                reply(callback, failure("SESSION_CHANGED"));
                return;
            }
            if (peer.uid().equals(owner.uid())) {
                reply(callback, failure("INVALID_PEER"));
                return;
            }
            try {
                String id = directId(owner.uid(), peer.uid());
                db.runInTransaction(() -> {
                    if (db.users().find(peer.uid()) == null) {
                        db.users().upsert(new UserEntity(peer.uid(), null, peer.phone(),
                                peer.displayName(), peer.avatarUrl(), peer.updatedAt()));
                    }
                    db.conversations().insertIfAbsent(new ConversationEntity(id, "DIRECT", null,
                            null, peer.uid(), null, null, null, 0, null, 0, false));
                });
                replyFor(owner, callback, new ApiResult.Success<>(id));
            } catch (RuntimeException storage) {
                reply(callback, failure("STORAGE_ERROR"));
            }
        });
    }

    @Override public LiveData<List<Message>> observeMessages(String conversationId, int limit) {
        Session owner = session;
        return Transformations.map(db.messages().observeMessages(conversationId, limit), rows -> {
            var messages = new ArrayList<Message>();
            if (!current(owner)) return messages;
            for (var row : rows) {
                messages.add(new Message(row.clientId(), row.text(), row.type(),
                        owner.uid().equals(row.senderId()), row.status(), row.serverOrderMicros() != null,
                        row.rejectionHttpStatus()));
            }
            return messages;
        });
    }

    public Runnable watchLatest(String id) {
        Session owner = session;
        if (!current(owner)) return () -> {};
        LiveData<Boolean> room = db.conversations().observeRemoteCreated(id);
        class Watch implements Observer<Boolean> {
            private ListenerRegistration listener;

            @Override public void onChanged(Boolean remoteCreated) {
                if (Boolean.TRUE.equals(remoteCreated) && current(owner)) {
                    if (listener == null) listener = remote.watchLatest(id, rows -> disk.execute(() -> {
                        if (!current(owner) || db.conversations().find(id) == null) return;
                        db.runInTransaction(() -> {
                            for (var row : rows) db.messages().upsertByClientId(row);
                        });
                    }));
                } else detach();
            }

            void detach() {
                if (listener != null) listener.remove();
                listener = null;
            }
        }
        var watch = new Watch();
        room.observeForever(watch);
        return () -> {
            room.removeObserver(watch);
            watch.detach();
        };
    }

    @Override public void sendText(String conversationId, String text, ResultCallback<String> callback) {
        String body = text == null ? "" : text.trim();
        if (body.isEmpty() || body.length() > 4000) {
            reply(callback, failure("INVALID_PAYLOAD"));
            return;
        }
        if (!api.configured()) {
            reply(callback, failure("API_UNCONFIGURED"));
            return;
        }
        Session owner = session;
        disk.execute(() -> {
            if (!current(owner)) {
                reply(callback, failure("SESSION_CHANGED"));
                return;
            }
            try {
                var room = db.conversations().find(conversationId);
                UserEntity sender = db.users().find(owner.uid());
                if (room == null || sender == null) {
                    reply(callback, failure("CONVERSATION_UNAVAILABLE"));
                    return;
                }
                String id = UUID.randomUUID().toString();
                long now = System.currentTimeMillis();
                db.runInTransaction(() -> {
                    db.messages().insertIfAbsent(new MessageEntity(id, conversationId, owner.uid(),
                            sender.displayName(), "TEXT", body, null, null, null, null, null, null, null, null,
                            now, null, "SENDING", 0));
                    if (!room.isRemoteCreated()) db.conversations().updatePreview(conversationId, owner.uid(), body, now);
                });
                schedule(owner, id);
                replyFor(owner, callback, new ApiResult.Success<>(id));
            } catch (RuntimeException storage) {
                reply(callback, failure("STORAGE_ERROR"));
            }
        });
    }

    @Override public void retry(String clientId, ResultCallback<Void> callback) {
        Session owner = session;
        if (!current(owner) || !api.configured()) {
            reply(callback, failure("UNAVAILABLE"));
            return;
        }
        sync.execute(() -> {
            try {
                MessageEntity row = onDisk(() -> current(owner) ? db.messages().find(clientId) : null);
                if (row == null || !owner.uid().equals(row.senderId()) || !"FAILED".equals(row.status())
                        || row.rejectionHttpStatus() != null) {
                    replyFor(owner, callback, failure("MESSAGE_UNAVAILABLE"));
                    return;
                }
                MessageEntity found = null;
                try {
                    if (current(owner)) found = remote.findConfirmation(row, owner.uid());
                } catch (InterruptedException interrupted) {
                    throw interrupted;
                } catch (Exception unavailable) {
                    // The retry is still safe with the original clientId.
                }
                MessageEntity confirmed = found;
                onDisk(() -> {
                    if (!current(owner)) return null;
                    if (confirmed != null) db.messages().upsertByClientId(confirmed);
                    else if (db.messages().requeue(clientId, owner.uid()) > 0) {
                        schedule(owner, clientId);
                    }
                    return null;
                });
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception error) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    /** Returns true when WorkManager should retry. */
    public boolean deliver(String uid, String clientId) {
        Session owner = session;
        if (!api.configured()) return false;
        if (!current(owner)) {
            FirebaseUser user = auth.getCurrentUser();
            return user != null && uid.equals(user.getUid());
        }
        if (!uid.equals(owner.uid())) return false;
        try {
            Pending pending = onDisk(() -> {
                if (!current(owner)) return null;
                MessageEntity row = db.messages().find(clientId);
                if (row == null || !uid.equals(row.senderId()) || !"SENDING".equals(row.status())) return null;
                ConversationEntity room = db.conversations().find(row.conversationId());
                if (room == null) return null;
                if (row.rejectionHttpStatus() == null && row.retryCount() < OutboxDelivery.MAX_ATTEMPTS) {
                    db.messages().recordAttempt(clientId, uid, row.retryCount() + 1);
                }
                return new Pending(row, room);
            });
            if (pending == null || !current(owner)) return false;

            MessageEntity row = pending.message();
            var attempt = new OutboxDelivery.Attempt() {
                @Override public MessageApi.Reply send(boolean refreshToken) throws IOException, InterruptedException {
                    try {
                        if (!current(owner)) throw new InterruptedException();
                        String token = ChatRemote.waitFor(owner.user().getIdToken(refreshToken)).getToken();
                        if (!current(owner) || Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        if (token == null) return new MessageApi.Reply(401, null);
                        return api.send(token, row, "DIRECT".equals(pending.room().type())
                                && !pending.room().isRemoteCreated() ? pending.room().peerUserId() : null);
                    } catch (InterruptedException cancelled) {
                        throw cancelled;
                    } catch (Exception unavailable) {
                        throw new IOException(unavailable);
                    }
                }

                @Override public MessageEntity findConfirmation() throws IOException, InterruptedException {
                    try {
                        if (!current(owner)) throw new InterruptedException();
                        return remote.findConfirmation(row, uid);
                    } catch (InterruptedException cancelled) {
                        throw cancelled;
                    } catch (Exception unavailable) {
                        throw new IOException(unavailable);
                    }
                }
            };
            OutboxDelivery.Decision decision = row.rejectionHttpStatus() == null
                    ? OutboxDelivery.deliver(row.retryCount(), attempt)
                    : OutboxDelivery.verify(attempt, row.rejectionHttpStatus());
            if (!current(owner)) return false;
            boolean retry = decision.status() == OutboxDelivery.Status.RETRY;
            if (retry && decision.rejection() == null) return true;
            onDisk(() -> {
                if (!current(owner)) return null;
                if (decision.confirmed() != null) db.messages().upsertByClientId(decision.confirmed());
                else if (decision.status() == OutboxDelivery.Status.SENT) {
                    db.messages().acknowledge(clientId, uid, decision.receiptMillis());
                } else db.messages().recordFailure(clientId, uid, retry ? "SENDING" : "FAILED",
                        decision.rejection());
                return null;
            });
            if (decision.status() == OutboxDelivery.Status.SENT) {
                main.execute(() -> { if (current(owner)) syncAll(null); });
            }
            return retry;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return current(owner);
        } catch (Exception unavailable) {
            return current(owner);
        }
    }

    @Override public void syncAll(ResultCallback<Void> callback) {
        Session owner = session;
        if (!current(owner)) {
            reply(callback, failure("SESSION_CHANGED"));
            return;
        }
        if (callback != null) queuedRefresh.add(callback);
        if (syncing == owner) {
            syncAgain = true;
            return;
        }
        syncing = owner;
        var callbacks = new ArrayList<>(queuedRefresh);
        queuedRefresh.clear();
        refresh.setValue(Refresh.REFRESHING);
        sync.execute(() -> {
            boolean success = syncRooms(owner);
            main.execute(() -> {
                for (var cb : callbacks) replyFor(owner, cb, success
                        ? new ApiResult.Success<>(null) : failure("UNAVAILABLE"));
                if (!current(owner) || syncing != owner) return;
                syncing = null;
                boolean again = syncAgain;
                syncAgain = false;
                refresh.setValue(success ? Refresh.IDLE : Refresh.FAILED);
                if (again) syncAll(null);
            });
        });
    }

    private boolean syncRooms(Session owner) {
        try {
            if (!current(owner)) return false;
            List<ChatRemote.RoomHeader> rooms = remote.rooms(owner.uid());
            onDisk(() -> {
                if (!current(owner)) return null;
                db.runInTransaction(() -> applyHeaders(rooms));
                return null;
            });
            boolean success = true;
            for (var header : rooms) {
                if (!current(owner)) return false;
                try {
                    catchUp(owner, header.room().id());
                } catch (Exception roomError) {
                    success = false;
                }
            }
            return success;
        } catch (Exception unavailable) {
            return false;
        }
    }

    private void applyHeaders(List<ChatRemote.RoomHeader> headers) {
        var active = new HashSet<String>();
        for (var header : headers) {
            ConversationEntity row = header.room();
            active.add(row.id());
            var previous = db.conversations().find(row.id());
            db.conversations().upsert(new ConversationEntity(row.id(), row.type(), row.title(), row.avatarUrl(),
                    row.peerUserId(), row.lastMessageText(), row.lastMessageType(), row.lastMessageSenderId(),
                    row.lastMessageAt(), row.myLastReadAt(), previous == null ? 0 : previous.unreadCount(), true));
            db.conversations().clearMembers(row.id());
            for (var member : header.members()) db.conversations().upsertMember(member);
            ChatSyncState old = state(row.id());
            Position marker = header.read();
            db.conversations().upsertSyncState(new ChatSyncState(row.id(), old.catchUpClientId(),
                    marker == null ? null : marker.micros(), marker == null ? null : marker.clientId()));
        }
        for (String id : db.conversations().remoteIds()) {
            if (!active.contains(id)) db.conversations().delete(id);
        }
    }

    @Override public void syncMissedMessages(String id, ResultCallback<Void> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                var row = onDisk(() -> current(owner) ? db.conversations().find(id) : null);
                if (row != null && row.isRemoteCreated()) catchUp(owner, id);
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private void catchUp(Session owner, String id) throws Exception {
        if (!current(owner)) return;
        String checkpoint = onDisk(() -> current(owner) ? state(id).catchUpClientId() : null);
        if (!current(owner)) return;
        var cursor = remote.cursor(id, checkpoint);
        do {
            if (!current(owner)) return;
            var page = remote.page(id, cursor, Query.Direction.ASCENDING);
            cursor = page.cursor();
            String last = cursor == null ? null : cursor.getId();
            onDisk(() -> {
                if (!current(owner) || db.conversations().find(id) == null) return null;
                db.runInTransaction(() -> {
                    for (var message : page.rows()) db.messages().upsertByClientId(message);
                    ChatSyncState old = state(id);
                    var advanced = new ChatSyncState(id, last, old.lastReadMicros(), old.lastReadClientId());
                    db.conversations().upsertSyncState(advanced);
                    if (!page.hasMore()) recount(owner, advanced);
                });
                return null;
            });
            if (!page.hasMore()) return;
        } while (true);
    }

    @Override public void loadOlder(String id, int visibleLimit, ResultCallback<Boolean> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                var room = onDisk(() -> current(owner) ? db.conversations().find(id) : null);
                if (room != null && onDisk(() -> current(owner)
                        && db.messages().countInConversation(id) > visibleLimit)) {
                    replyFor(owner, callback, new ApiResult.Success<>(true));
                    return;
                }
                if (room == null || !room.isRemoteCreated()) {
                    replyFor(owner, callback, new ApiResult.Success<>(false));
                    return;
                }
                String oldest = onDisk(() -> current(owner) ? db.messages().oldestConfirmedId(id) : null);
                if (!current(owner)) { reply(callback, failure("SESSION_CHANGED")); return; }
                var page = remote.page(id, remote.cursor(id, oldest), Query.Direction.DESCENDING);
                onDisk(() -> {
                    if (!current(owner) || db.conversations().find(id) == null) return null;
                    db.runInTransaction(() -> {
                        for (var row : page.rows()) db.messages().upsertByClientId(row);
                    });
                    return null;
                });
                boolean expanded = onDisk(() -> current(owner) && db.messages().countInConversation(id) > visibleLimit);
                replyFor(owner, callback, new ApiResult.Success<>(expanded));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    @Override public void markAsRead(String id, String visibleClientId, ResultCallback<Void> callback) {
        Session owner = session;
        sync.execute(() -> {
            try {
                MessageEntity seen = onDisk(() -> {
                    if (!current(owner)) return null;
                    ChatSyncState state = state(id);
                    if (state.catchUpClientId() == null) return null;
                    MessageEntity row = db.messages().find(visibleClientId);
                    MessageEntity latestSynced = db.messages().find(state.catchUpClientId());
                    if (row == null || !row.conversationId().equals(id) || row.serverOrderMicros() == null
                            || latestSynced == null || latestSynced.serverOrderMicros() == null) return null;
                    Position next = position(row);
                    if (next.compareTo(position(latestSynced)) > 0) return null;
                    if (state.lastReadMicros() != null
                            && next.compareTo(new Position(state.lastReadMicros(), state.lastReadClientId())) <= 0) return null;
                    return row;
                });
                if (seen != null && current(owner)) {
                    Position mark = remote.markRead(id, owner.uid(), seen);
                    onDisk(() -> {
                        if (!current(owner) || db.conversations().find(id) == null) return null;
                        db.runInTransaction(() -> {
                            var next = new ChatSyncState(id, state(id).catchUpClientId(), mark.micros(), mark.clientId());
                            db.conversations().upsertSyncState(next);
                            recount(owner, next);
                        });
                        return null;
                    });
                }
                replyFor(owner, callback, new ApiResult.Success<>(null));
            } catch (Exception unavailable) {
                replyFor(owner, callback, failure("UNAVAILABLE"));
            }
        });
    }

    private static Position position(MessageEntity row) {
        return new Position(row.serverOrderMicros(), row.clientId());
    }

    private ChatSyncState state(String id) {
        ChatSyncState row = db.conversations().syncState(id);
        return row != null ? row : new ChatSyncState(id, null, null, null);
    }

    private void recount(Session owner, ChatSyncState state) {
        MessageEntity upper = state.catchUpClientId() == null ? null : db.messages().find(state.catchUpClientId());
        int count = upper == null ? 0 : db.messages().unread(state.conversationId(), owner.uid(),
                state.lastReadMicros(), state.lastReadClientId(), upper.serverOrderMicros(), upper.clientId());
        db.conversations().updateUnread(state.conversationId(), count,
                state.lastReadMicros() == null ? null : state.lastReadMicros() / 1000);
    }

    private <T> T onDisk(Callable<T> job) throws Exception {
        FutureTask<T> task = new FutureTask<>(job);
        disk.execute(task);
        return task.get();
    }

    private void schedule(Session owner, String id) {
        if (!current(owner)) return;
        try {
            work.enqueue(owner.uid(), id);
        } catch (IllegalStateException unavailable) {
            Log.w("ChatRepository", "Outbox enqueue failed. The pending row is available for recovery.");
        }
    }

    private static <T> ApiResult<T> failure(String code) { return new ApiResult.Failure<>(code, code); }

    private <T> void reply(ResultCallback<T> callback, ApiResult<T> result) {
        if (callback != null) main.execute(() -> callback.onResult(result));
    }

    private <T> void replyFor(Session owner, ResultCallback<T> callback, ApiResult<T> result) {
        if (callback != null) main.execute(() -> callback.onResult(current(owner) ? result : failure("SESSION_CHANGED")));
    }
}
