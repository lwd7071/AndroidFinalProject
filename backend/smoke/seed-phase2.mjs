import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { deleteApp, initializeApp } from 'firebase/app';
import { connectAuthEmulator, createUserWithEmailAndPassword, getAuth, signInWithEmailAndPassword } from 'firebase/auth';
import { collection, doc, getDocs, Timestamp, writeBatch } from 'firebase/firestore';

const projectId = 'demo-android-final-project';
const email = 'phase2-sync@example.test';
const password = 'phase2-emulator-only';
const app = initializeApp({ apiKey: 'demo-emulator-only', projectId });
const auth = getAuth(app);
connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });

let env;
async function account(address) {
  try {
    return (await createUserWithEmailAndPassword(auth, address, password)).user;
  } catch (error) {
    if (error.code !== 'auth/email-already-in-use') throw error;
    return (await signInWithEmailAndPassword(auth, address, password)).user;
  }
}

try {
  const user = await account(email);
  const recipient = await account('phase2-peer@example.test');
  const extra = await account('phase2-extra@example.test');
  env = await initializeTestEnvironment({ projectId, firestore: { host: '127.0.0.1', port: 8080 } });
  await env.withSecurityRulesDisabled(async context => {
    const firestore = context.firestore();
    const batch = writeBatch(firestore);
    const peer = 'phase2-fixture-peer';
    const now = Timestamp.fromMillis(2_000_000);
    for (const [entry, contact, name, phone] of [
      [user, recipient, 'Sync test', '0900123456'],
      [recipient, user, 'Phase 2 peer', '0900123457'],
    ]) {
      batch.set(doc(firestore, 'users', entry.uid), { uid: entry.uid, phone,
        displayName: name, displayNameLower: name.toLowerCase(), createdAt: now, updatedAt: now });
      batch.set(doc(firestore, 'phone_index', phone), { uid: entry.uid, phone, createdAt: now });
      batch.set(doc(firestore, 'users', entry.uid, 'contacts', contact.uid), { contactUid: contact.uid, addedAt: now });
    }
    batch.set(doc(firestore, 'users', extra.uid), { uid: extra.uid, phone: '0900123458',
      displayName: 'Phase 2 extra', displayNameLower: 'phase 2 extra', createdAt: now, updatedAt: now });
    batch.set(doc(firestore, 'phone_index', '0900123458'), {
      uid: extra.uid, phone: '0900123458', createdAt: now });
    batch.set(doc(firestore, 'users', user.uid, 'contacts', extra.uid), {
      contactUid: extra.uid, addedAt: now });
    batch.set(doc(firestore, 'users', extra.uid, 'contacts', user.uid), {
      contactUid: user.uid, addedAt: now });
    const directId = 'direct_' + [user.uid, recipient.uid].sort().join('_');
    const direct = doc(firestore, 'conversations', directId);
    for (const message of (await getDocs(collection(direct, 'messages'))).docs) batch.delete(message.ref);
    batch.delete(direct);
    batch.set(doc(firestore, 'conversations', 'phase2-fixture-empty'), {
      id: 'phase2-fixture-empty', type: 'GROUP', title: 'Empty group',
      participantIds: [user.uid, recipient.uid, peer], adminIds: [user.uid], createdAt: now,
    });
    for (const [id, prefix, count] of [
      ['phase2-fixture-room', 'm', 101],
      ['phase2-fixture-other', 'x', 1],
      ['phase2-fixture-long', 'long-', 1],
      ['phase2-notification-revoked', 'notice-', 1],
    ]) {
      const expectedIds = new Set(Array.from({ length: count }, (_, index) =>
        prefix + String(index).padStart(3, '0')));
      for (const existing of (await getDocs(collection(firestore, 'conversations', id, 'messages'))).docs) {
        if (!expectedIds.has(existing.id)) batch.delete(existing.ref);
      }
      batch.set(doc(firestore, 'conversations', id), { id, type: 'GROUP', title: id,
        participantIds: [user.uid, recipient.uid, peer], adminIds: [id === 'phase2-notification-revoked' ? recipient.uid : user.uid], memberNames: { [peer]: 'Peer' },
        lastMessageAt: now, lastMessageText: 'Fixture message', lastMessageSenderId: peer,
        lastMessageType: 'TEXT', createdAt: now });
      for (let i = 0; i < count; i++) {
        const clientId = prefix + String(i).padStart(3, '0');
        const text = prefix === 'long-' ? 'Long fixture message. '.repeat(180).trim() : 'Fixture message ' + i;
        batch.set(doc(firestore, 'conversations', id, 'messages', clientId), {
          clientId, conversationId: id, senderId: peer, senderName: 'Peer', type: 'TEXT',
          text, createdAt: now,
        });
      }
    }
    await batch.commit();
  });
  console.log('Seeded Phase 2 rooms on the local emulator.');
} finally {
  await env?.cleanup();
  await deleteApp(app);
}
