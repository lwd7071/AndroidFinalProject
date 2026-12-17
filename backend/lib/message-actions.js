import { authenticatedUid, isDocumentId, readJson, writeJson } from './http.js';
import { locationPayload, originalPayload } from './message-payload.js';

const emojiChoices = new Set(['👍', '❤️', '😂', '😮', '😢', '🙏']);
const editWindowMs = 48 * 60 * 60 * 1000;
const denied = { status: 403, code: 'MESSAGE_FORBIDDEN' };
const conflict = { status: 409, code: 'MESSAGE_CHANGED' };

function parse(body) {
  if (!body || ![body.id, body.clientId, body.operationId].every(isDocumentId)
      || !['edit', 'unsend', 'reaction', 'pin', 'unpin', 'vote'].includes(body.action) || !Number.isSafeInteger(body.expectedVersion)
      || body.expectedVersion < 0) return null;
  const text = typeof body.text === 'string' ? body.text.trim() : '';
  if (body.action === 'edit' && (!text || text.length > 4000)) return null;
  if (body.action === 'reaction' && text && !emojiChoices.has(text)) return null;
  if (body.action === 'vote' && text && !/^[0-4]$/.test(text)) return null;
  return { id: body.id, clientId: body.clientId, operationId: body.operationId,
    action: body.action, expectedVersion: body.expectedVersion, text };
}

async function changeMessage({ db, serverTimestamp }, uid, input, now) {
  const room = db.collection('conversations').doc(input.id);
  const target = room.collection('messages').doc(input.clientId);
  const request = room.collection('messageRequests').doc(input.clientId);
  const operation = room.collection('messageOperations').doc(input.operationId);
  const fingerprint = originalPayload(JSON.stringify([input.action, input.clientId, input.expectedVersion, input.text]));
  return db.runTransaction(async tx => {
    const header = await tx.get(room);
    if (!header.get('participantIds')?.includes(uid)) return denied;
    const existingOperation = await tx.get(operation);
    if (existingOperation.exists) {
      return existingOperation.get('uid') === uid && existingOperation.get('fingerprint') === fingerprint
        ? { version: existingOperation.get('version') } : conflict;
    }
    const message = await tx.get(target);
    if (!message.exists || message.get('type') === 'SYSTEM') return denied;
    const version = message.get('version') ?? 0;
    if (message.get('unsentAt')) return conflict;
    const stamp = serverTimestamp();
    if (input.action === 'reaction') {
      const reactions = new Map(Object.entries(message.get('reactions') ?? {}));
      if (input.text) reactions.set(uid, input.text);
      else reactions.delete(uid);
      tx.update(target, { reactions: Object.fromEntries(reactions), version: version + 1, updatedAt: stamp });
      tx.update(room, { lastMutationAt: stamp });
      tx.create(operation, { uid, fingerprint, version: version + 1 });
      return { version: version + 1 };
    }
    if (input.action === 'vote') {
      if (message.get('type') !== 'POLL') return denied;
      const poll = message.get('poll');
      const options = Array.isArray(poll?.options) ? poll.options : [];
      const choice = input.text === '' ? null : Number(input.text);
      if (choice !== null && (!Number.isInteger(choice) || choice < 0 || choice >= options.length)) {
        return { status: 400, code: 'INVALID_PAYLOAD' };
      }
      const votes = new Map(Object.entries(poll?.votes ?? {}));
      if (choice === null) votes.delete(uid);
      else votes.set(uid, choice);
      tx.update(target, {
        poll: { ...poll, votes: Object.fromEntries(votes) },
        version: version + 1,
        updatedAt: stamp,
      });
      tx.update(room, { lastMutationAt: stamp });
      tx.create(operation, { uid, fingerprint, version: version + 1 });
      return { version: version + 1 };
    }
    if (input.action === 'pin' || input.action === 'unpin') {
      if (header.get('type') === 'GROUP' && !header.get('adminIds')?.includes(uid)) return denied;
      const ids = new Set(header.get('pinnedIds') ?? []);
      if (input.action === 'pin') {
        if (!ids.has(input.clientId) && ids.size >= 5) return { status: 409, code: 'PIN_LIMIT' };
        ids.add(input.clientId);
      } else ids.delete(input.clientId);
      tx.update(target, { pinnedAt: input.action === 'pin' ? stamp : null, version: version + 1, updatedAt: stamp });
      tx.update(room, { pinnedIds: [...ids], lastMutationAt: stamp });
      tx.create(operation, { uid, fingerprint, version: version + 1 });
      return { version: version + 1 };
    }
    const type = message.get('type');
    if (message.get('senderId') !== uid || !['TEXT', 'IMAGE', 'FILE', 'AUDIO', 'VIDEO', 'LOCATION'].includes(type)
        || (input.action === 'edit' && type !== 'TEXT')) return denied;
    if (version !== input.expectedVersion) return conflict;
    const createdAt = message.get('createdAt');
    const editing = input.action === 'edit';
    if (editing && now() - createdAt.toMillis() >= editWindowMs) {
      return { status: 403, code: 'EDIT_EXPIRED' };
    }
    if (editing && input.text === message.get('text')) return { version };

    const original = await tx.get(request);
    if (!original.exists) {
      const forwardedFrom = message.get('forwardedFrom');
      const text = message.get('text');
      const replyToId = message.get('replyToId');
      const fingerprint = type === 'LOCATION'
        ? locationPayload(message.get('latitude'), message.get('longitude'), forwardedFrom, replyToId)
        : originalPayload(forwardedFrom == null ? text : [text, forwardedFrom], replyToId);
      tx.create(request, { fingerprint });
    }
    const changes = editing ? { text: input.text, editedAt: stamp }
      : { text: null, unsentAt: stamp, replyToId: null, reactions: {}, pinnedAt: null,
        ...(type === 'LOCATION' ? { latitude: null, longitude: null }
          : type === 'TEXT' ? {} : { fileName: null, fileSize: null, mediaUrl: null, mimeType: null, durationMs: null }) };
    tx.update(target, { ...changes, version: version + 1, updatedAt: stamp });
    const previewId = header.get('lastMessageId');
    const legacyPreview = previewId == null && header.get('lastMessageAt')?.isEqual(createdAt)
      && header.get('lastMessageSenderId') === uid && header.get('lastMessageText') === message.get('text');
    const preview = previewId === input.clientId || legacyPreview
      ? { lastMessageId: input.clientId, lastMessageText: changes.text } : {};
    const pinnedIds = header.get('pinnedIds') ?? [];
    tx.update(room, { ...preview, lastMutationAt: stamp,
      ...(!editing && pinnedIds.includes(input.clientId) ? { pinnedIds: pinnedIds.filter(id => id !== input.clientId) } : {}) });
    tx.create(operation, { uid, fingerprint, version: version + 1 });
    return { version: version + 1 };
  });
}

export function createMessageActionsHandler(getFirebase, now = Date.now) {
  return async (request, response) => {
    if (request.method !== 'POST') {
      response.setHeader('Allow', 'POST');
      return writeJson(response, 405, { code: 'METHOD_NOT_ALLOWED', message: 'Use POST.' });
    }
    try {
      const firebase = getFirebase();
      const uid = await authenticatedUid(request, firebase.auth);
      if (!uid) return writeJson(response, 401, { code: 'UNAUTHENTICATED' });
      const input = parse(await readJson(request));
      if (!input) return writeJson(response, 400, { code: 'INVALID_PAYLOAD' });
      const result = await changeMessage(firebase, uid, input, now);
      return writeJson(response, result.status ?? 200, result);
    } catch {
      return writeJson(response, 503, { code: 'TEMPORARY_UNAVAILABLE' });
    }
  };
}
