import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { after, before, beforeEach, test } from 'node:test';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  collection, deleteDoc, doc, getDoc, getDocs, query, serverTimestamp,
  setDoc, Timestamp, updateDoc, where, writeBatch,
} from 'firebase/firestore';

const projectId = 'demo-android-final-project';
const firstPhone = '0901234567';
const secondPhone = '0912345678';
const unusedPhone = '0923456789';
let environment;

before(async () => {
  environment = await initializeTestEnvironment({
    projectId,
    firestore: { rules: await readFile(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
beforeEach(async () => { await environment.clearFirestore(); });
after(async () => { await environment?.cleanup(); });

test('call signals are private to participants and owned by their sender', async () => {
  await environment.withSecurityRulesDisabled(async context => {
    await setDoc(doc(context.firestore(), 'calls', 'test-call'), {
      callerUid: 'an', recipientUid: 'bao', conversationId: 'direct_an_bao',
      kind: 'AUDIO', state: 'RINGING', createdAt: Timestamp.now(),
      expiresAt: Timestamp.fromMillis(Date.now() + 60_000),
    });
  });
  const an = client('an');
  const bao = client('bao');
  const stranger = client('stranger');
  const signal = (db, id) => doc(db, 'calls', 'test-call', 'signals', id);
  await assertSucceeds(getDoc(doc(an, 'calls', 'test-call')));
  await assertSucceeds(getDoc(doc(bao, 'calls', 'test-call')));
  await assertFails(getDoc(doc(stranger, 'calls', 'test-call')));
  await assertSucceeds(setDoc(signal(an, 'offer'), {
    senderUid: 'an', type: 'OFFER', value: 'sdp', createdAt: serverTimestamp(),
  }));
  await assertFails(setDoc(signal(bao, 'forged'), {
    senderUid: 'an', type: 'ANSWER', value: 'sdp', createdAt: serverTimestamp(),
  }));
  await assertFails(setDoc(signal(stranger, 'intruder'), {
    senderUid: 'stranger', type: 'CANDIDATE', value: 'ice', createdAt: serverTimestamp(),
  }));
  await assertSucceeds(getDoc(signal(bao, 'offer')));
  await assertFails(getDoc(signal(stranger, 'offer')));
  await assertFails(updateDoc(signal(an, 'offer'), { value: 'tampered' }));
  await assertFails(setDoc(doc(an, 'activeCalls', 'an'), { callId: 'test-call' }));
});

const client = uid => environment.authenticatedContext(uid).firestore();
const user = (db, uid) => doc(db, 'users', uid);
const index = (db, phone) => doc(db, 'phone_index', phone);
const profile = (uid, phone) => ({
  uid, phone, displayName: 'An', displayNameLower: 'an', avatarUrl: null,
  createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
});
const phoneIndex = (uid, phone) => ({ uid, phone, createdAt: serverTimestamp() });

function register(db, uid, phone) {
  const batch = writeBatch(db);
  batch.set(user(db, uid), profile(uid, phone));
  batch.set(index(db, phone), phoneIndex(uid, phone));
  return batch.commit();
}

function changePhone(db, uid, oldPhone, newPhone) {
  const batch = writeBatch(db);
  batch.set(index(db, newPhone), phoneIndex(uid, newPhone));
  batch.update(user(db, uid), { phone: newPhone, updatedAt: serverTimestamp() });
  batch.delete(index(db, oldPhone));
  return batch.commit();
}

test('registration requires an atomic profile and phone index write', async () => {
  const an = client('an');
  await assertFails(setDoc(user(an, 'an'), profile('an', firstPhone)));
  await assertFails(setDoc(index(an, firstPhone), phoneIndex('an', firstPhone)));
  await assertSucceeds(register(an, 'an', firstPhone));
  await assertFails(register(client('bao'), 'bao', firstPhone));
  assert.equal((await getDoc(index(an, firstPhone))).data().uid, 'an');
});

for (const [uid, phone, name, lower] of [
  ['duc', firstPhone, 'Đức', 'đức'],
  ['anh', secondPhone, 'Ánh', 'ánh'],
  ['em', unusedPhone, 'Êm', 'êm'],
]) {
  test(`registration accepts Unicode lowercase search name ${name}`, async () => {
    const db = client(uid);
    const batch = writeBatch(db);
    batch.set(user(db, uid), {
      ...profile(uid, phone), displayName: name, displayNameLower: lower,
    });
    batch.set(index(db, phone), phoneIndex(uid, phone));
    await assertSucceeds(batch.commit());
    await assertFails(updateDoc(user(db, uid), {
      displayNameLower: name.toUpperCase(), updatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(user(db, uid), {
      displayNameLower: '', updatedAt: serverTimestamp(),
    }));
  });
}

test('completing an incomplete profile can reuse the same UID index', async () => {
  await environment.withSecurityRulesDisabled(context =>
    setDoc(index(context.firestore(), firstPhone), {
      uid: 'an', phone: firstPhone, createdAt: Timestamp.fromMillis(1),
    }));
  const an = client('an');
  await assertSucceeds(setDoc(user(an, 'an'), profile('an', firstPhone)));
  assert.equal((await getDoc(index(an, firstPhone))).data().createdAt.toMillis(), 1);
});

test('changing phones releases the old number, keeps UID and rejects an occupied number', async () => {
  const an = client('an');
  await assertSucceeds(register(an, 'an', firstPhone));
  await assertSucceeds(register(client('bao'), 'bao', secondPhone));
  await assertFails(updateDoc(user(an, 'an'), { phone: unusedPhone, updatedAt: serverTimestamp() }));
  await assertFails(deleteDoc(index(an, firstPhone)));
  await assertFails(changePhone(an, 'an', firstPhone, secondPhone));
  await assertSucceeds(changePhone(an, 'an', firstPhone, unusedPhone));
  assert.equal((await getDoc(user(an, 'an'))).data().uid, 'an');
  assert.equal((await getDoc(user(an, 'an'))).data().phone, unusedPhone);
  assert.equal((await getDoc(index(an, firstPhone))).exists(), false);
});

test('public profile excludes email and a rename can update its searchable name', async () => {
  const an = client('an');
  const bao = client('bao');
  await assertSucceeds(register(an, 'an', firstPhone));
  await assertFails(updateDoc(user(an, 'an'), { email: 'an@example.com', updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(user(an, 'an'), { uid: 'bao', updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(user(an, 'an'), {
    displayName: 'An mới', displayNameLower: 'an mới', updatedAt: serverTimestamp(),
  }));
  assert.equal((await assertSucceeds(getDoc(user(bao, 'an')))).data().email, undefined);
  await assertFails(getDoc(user(environment.unauthenticatedContext().firestore(), 'an')));
  await assertSucceeds(getDoc(index(bao, firstPhone)));
  await assertFails(getDocs(collection(bao, 'phone_index')));
});

test('profile avatar is readable by another account but only the backend can change it', async () => {
  const an = client('an');
  await assertSucceeds(register(an, 'an', firstPhone));
  const url = 'https://res.cloudinary.com/demo/image/upload/v1/profile_avatars/avatar.jpg';
  await assertFails(updateDoc(doc(an, 'users/an'), { avatarUrl: url, updatedAt: serverTimestamp() }));
  await environment.withSecurityRulesDisabled(context =>
    updateDoc(doc(context.firestore(), 'users/an'), { avatarUrl: url, updatedAt: serverTimestamp() }));
  assert.equal((await assertSucceeds(getDoc(doc(client('bao'), 'users/an')))).data().avatarUrl, url);
});

test('contacts and device tokens are private to their owner', async () => {
  const an = client('an');
  const bao = client('bao');
  await assertSucceeds(register(an, 'an', firstPhone));
  await assertSucceeds(register(bao, 'bao', secondPhone));
  const contact = db => doc(db, 'users/an/contacts/bao');
  const device = db => doc(db, 'users/an/devices/phone');
  await assertSucceeds(setDoc(contact(an), { contactUid: 'bao', addedAt: serverTimestamp() }));
  await assertFails(getDoc(contact(bao)));
  await assertFails(deleteDoc(contact(bao)));
  await assertSucceeds(setDoc(device(an), { fcmToken: 'test-token', updatedAt: serverTimestamp() }));
  await assertFails(getDoc(device(bao)));
  const tablet = doc(an, 'users/an/devices/tablet');
  await assertSucceeds(setDoc(tablet, { fcmToken: 'tablet-token', updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(device(an), { fcmToken: 'new-token', updatedAt: serverTimestamp() }));
  await assertFails(deleteDoc(device(bao)));
  await assertSucceeds(deleteDoc(device(an)));
  assert.equal((await getDoc(device(an))).exists(), false);
  assert.equal((await getDoc(tablet)).data().fcmToken, 'tablet-token');
});

test('room membership controls message reads and clients cannot change messages or headers', async () => {
  await environment.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    await setDoc(doc(db, 'conversations/room'), { participantIds: ['an', 'bao'], type: 'DIRECT' });
    await setDoc(doc(db, 'conversations/room/messages/sample'), { text: 'test' });
  });
  const an = client('an');
  const outsider = client('outsider');
  const room = db => doc(db, 'conversations/room');
  await assertSucceeds(getDoc(room(an)));
  await assertSucceeds(getDocs(query(collection(an, 'conversations'), where('participantIds', 'array-contains', 'an'))));
  await assertFails(getDoc(room(outsider)));
  await assertSucceeds(getDocs(collection(an, 'conversations/room/messages')));
  await assertFails(getDoc(doc(outsider, 'conversations/room/messages/sample')));
  await assertFails(getDocs(collection(an, 'conversations')));
  await assertFails(updateDoc(room(an), { title: 'New title' }));
  await assertFails(setDoc(doc(an, 'conversations/room/messages/sample'), { text: 'test' }));
  await assertFails(updateDoc(room(an), { lastMessageText: 'changed' }));
});

test('group membership and admin mutations are reserved for the group API', async () => {
  const an = client('an');
  const bao = client('bao');
  const group = db => doc(db, 'conversations/group');
  const data = { id: 'group', type: 'GROUP', title: 'Nhom', participantIds: ['an', 'bao', 'chi'],
    adminIds: ['an'], memberNames: { an: 'An', bao: 'Bao', chi: 'Chi' }, createdAt: serverTimestamp() };
  await assertFails(setDoc(group(an), data));
  await environment.withSecurityRulesDisabled(context => setDoc(group(context.firestore()), data));
  await assertSucceeds(getDoc(group(bao)));
  await assertFails(updateDoc(group(bao), { adminIds: ['bao'] }));
  await assertFails(updateDoc(group(an), { title: 'Nhom moi' }));
  await assertFails(updateDoc(group(an), { participantIds: ['an', 'chi'] }));
  await environment.withSecurityRulesDisabled(context =>
    updateDoc(group(context.firestore()), { participantIds: ['an', 'chi'] }));
  await assertFails(getDoc(group(bao)));
  await assertFails(getDoc(doc(an, 'conversations/group/messageRequests/sample')));
  await assertFails(getDoc(doc(an, 'conversations/group/messageOperations/sample')));
});

test('a read marker is tied to a real message, only updates the current UID and never regresses', async () => {
  const stamp = Timestamp.fromMillis(1000);
  await environment.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    await setDoc(doc(db, 'conversations/room'), { participantIds: ['an', 'bao'], type: 'DIRECT' });
    await setDoc(doc(db, 'conversations/room/messages/a'), { createdAt: stamp });
    await setDoc(doc(db, 'conversations/room/messages/b'), { createdAt: stamp });
  });
  const room = doc(client('an'), 'conversations/room');
  await assertFails(updateDoc(room, { 'lastReadAt.bao': stamp, 'lastReadIds.bao': 'b' }));
  await assertFails(updateDoc(room, { 'lastReadAt.an': Timestamp.fromMillis(2000), 'lastReadIds.an': 'b' }));
  await assertSucceeds(updateDoc(room, { 'lastReadAt.an': stamp, 'lastReadIds.an': 'b' }));
  await assertFails(updateDoc(room, { 'lastReadAt.an': stamp, 'lastReadIds.an': 'a' }));
});

test('two members advance independent read positions and a removed member cannot advance theirs', async () => {
  const first = Timestamp.fromMillis(1000), second = Timestamp.fromMillis(2000);
  const path = 'conversations/group';
  await environment.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    await setDoc(doc(db, path), { type: 'GROUP', participantIds: ['an', 'bao', 'chi'] });
    await setDoc(doc(db, `${path}/messages/a`), { createdAt: first });
    await setDoc(doc(db, `${path}/messages/b`), { createdAt: second });
  });
  const bao = doc(client('bao'), path), chi = doc(client('chi'), path);
  await assertSucceeds(updateDoc(bao, { 'lastReadAt.bao': first, 'lastReadIds.bao': 'a' }));
  assert.deepEqual((await getDoc(chi)).data().lastReadIds, { bao: 'a' });
  await assertSucceeds(updateDoc(chi, { 'lastReadAt.chi': second, 'lastReadIds.chi': 'b' }));
  assert.deepEqual((await getDoc(bao)).data().lastReadIds, { bao: 'a', chi: 'b' });
  await environment.withSecurityRulesDisabled(context =>
    updateDoc(doc(context.firestore(), path), { participantIds: ['an', 'chi'] }));
  await assertFails(updateDoc(bao, { 'lastReadAt.bao': second, 'lastReadIds.bao': 'b' }));
  await assertFails(getDoc(doc(client('bao'), `${path}/messages/b`)));
});

test('delivery and typing markers are scoped to the authenticated member', async () => {
  const stamp = Timestamp.fromMillis(1000);
  await environment.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    await setDoc(doc(db, 'conversations/room'), { participantIds: ['an', 'bao'], type: 'DIRECT' });
    await setDoc(doc(db, 'conversations/room/messages/a'), { createdAt: stamp });
  });
  const an = client('an');
  const room = doc(an, 'conversations/room');
  await assertFails(updateDoc(room, { lastDeliveredAt: { bao: stamp }, lastDeliveredIds: { bao: 'a' } }));
  await assertSucceeds(updateDoc(room, { lastDeliveredAt: { an: stamp }, lastDeliveredIds: { an: 'a' } }));
  const typing = uid => doc(an, 'conversations/room/typing', uid);
  await assertFails(setDoc(typing('bao'), { at: serverTimestamp() }));
  await assertSucceeds(setDoc(typing('an'), { at: serverTimestamp() }));
  await assertFails(setDoc(typing('an'), { at: serverTimestamp() }));
  await assertFails(getDoc(doc(client('chi'), 'conversations/room/typing/an')));
});

test('users collection disallows public list while allowing targeted get, privacy settings, blocked read, and extended device metadata', async () => {
  const an = client('an');
  const bao = client('bao');
  await assertSucceeds(register(an, 'an', firstPhone));
  await assertSucceeds(register(bao, 'bao', secondPhone));

  // Public list on users is denied to prevent PII enumeration
  await assertFails(getDocs(collection(bao, 'users')));
  await assertSucceeds(getDoc(user(bao, 'an')));

  // Privacy settings are owner-only and schema-validated
  const privacy = db => doc(db, 'users/an/settings/privacy');
  const presence = db => doc(db, 'presence/an');
  const validPrivacy = {
    showOnlineStatus: false,
    sendReadReceipts: true,
    discoverableByName: false,
    groupInvitePolicy: 'CONTACTS_ONLY',
    updatedAt: serverTimestamp(),
  };
  await assertSucceeds(setDoc(presence(an), { online: true, lastSeenAt: serverTimestamp() }));
  await assertSucceeds(getDoc(presence(bao)));
  await assertSucceeds(setDoc(privacy(an), validPrivacy));
  await assertSucceeds(getDoc(presence(an)));
  await assertFails(getDoc(presence(bao)));
  await assertSucceeds(getDoc(privacy(an)));
  await assertFails(getDoc(privacy(bao)));
  await assertFails(setDoc(privacy(bao), validPrivacy));
  await assertFails(setDoc(privacy(an), { ...validPrivacy, groupInvitePolicy: 'INVALID' }));
  await assertFails(setDoc(privacy(an), { ...validPrivacy, extra: true }));

  // Blocked list is owner-readable but server-only writable
  const blocked = db => doc(db, 'users/an/blocked/bao');
  await assertFails(setDoc(blocked(an), { targetUid: 'bao', blockedAt: serverTimestamp() }));
  await environment.withSecurityRulesDisabled(context =>
    setDoc(blocked(context.firestore()), { targetUid: 'bao', blockedAt: serverTimestamp() }));
  await assertSucceeds(getDoc(blocked(an)));
  await assertSucceeds(getDocs(collection(an, 'users/an/blocked')));
  await assertFails(getDoc(blocked(bao)));

  // Extended device metadata for Active Devices management
  const device = db => doc(db, 'users/an/devices/pixel');
  await assertSucceeds(setDoc(device(an), {
    fcmToken: 'tok-1',
    deviceName: 'Google Pixel 8',
    platform: 'android',
    updatedAt: serverTimestamp(),
    lastActiveAt: serverTimestamp(),
  }));
  await assertFails(setDoc(device(an), {
    fcmToken: 'tok-1',
    platform: 'invalid-os',
    updatedAt: serverTimestamp(),
  }));
});
