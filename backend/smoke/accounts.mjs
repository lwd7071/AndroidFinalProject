import assert from 'node:assert/strict';
import { randomInt, randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { deleteApp, initializeApp } from 'firebase/app';
import { connectAuthEmulator, createUserWithEmailAndPassword, getAuth,
  signInWithEmailAndPassword, signOut } from 'firebase/auth';
import { connectFirestoreEmulator, doc, getDocFromServer, getFirestore,
  runTransaction, serverTimestamp, setDoc, terminate } from 'firebase/firestore';

const projectId = 'demo-android-final-project';
const password = 'demo-password';

// Backend integration smoke only: Android repository, Room and navigation are covered separately.
test('Auth-only recovery, phone ownership and private contacts', async () => {
  const app = initializeApp({ projectId, apiKey: 'demo-emulator-only' }, randomUUID());
  const auth = getAuth(app);
  const db = getFirestore(app);
  connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
  connectFirestoreEmulator(db, '127.0.0.1', 8080);
  const emailA = `${randomUUID()}@example.test`;
  const emailB = `${randomUUID()}@example.test`;
  const base = randomInt(100_000_000, 999_999_990);
  const phoneA = `0${base}`, phoneB = `0${base + 1}`, newPhone = `0${base + 2}`;
  const profile = (uid) => doc(db, 'users', uid);
  const index = (phone) => doc(db, 'phone_index', phone);
  const phoneEntry = (uid, phone) => ({ uid, phone, createdAt: serverTimestamp() });
  const createProfile = (uid, displayName, phone) => runTransaction(db, async (tx) => {
    const existing = await tx.get(index(phone));
    if (existing.exists()) throw new Error('PHONE_ALREADY_EXISTS');
    tx.set(index(phone), phoneEntry(uid, phone));
    tx.set(profile(uid), { uid, phone, displayName, displayNameLower: displayName.toLowerCase(),
      createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
  });
  try {
    const { user: a } = await createUserWithEmailAndPassword(auth, emailA, password);
    await createProfile(a.uid, 'An', phoneA);
    await signOut(auth);
    const { user: b } = await createUserWithEmailAndPassword(auth, emailB, password);
    await assert.rejects(createProfile(b.uid, 'Bình', phoneA), /PHONE_ALREADY_EXISTS/);
    await signOut(auth);
    await signInWithEmailAndPassword(auth, emailB, password);
    assert.equal((await getDocFromServer(profile(b.uid))).exists(), false);
    await createProfile(b.uid, 'Bình', phoneB);
    await runTransaction(db, async (tx) => {
      assert.equal((await tx.get(index(phoneB))).data().uid, b.uid);
      assert.equal((await tx.get(index(newPhone))).exists(), false);
      tx.set(index(newPhone), phoneEntry(b.uid, newPhone));
      tx.update(profile(b.uid), { phone: newPhone, updatedAt: serverTimestamp() });
      tx.delete(index(phoneB));
    });
    assert.equal((await getDocFromServer(index(phoneB))).exists(), false);
    assert.equal((await getDocFromServer(index(newPhone))).data().uid, b.uid);
    assert.equal((await getDocFromServer(profile(a.uid))).data().email, undefined);
    const contact = doc(db, 'users', b.uid, 'contacts', a.uid);
    await setDoc(contact, { contactUid: a.uid, addedAt: serverTimestamp() });
    assert.equal((await getDocFromServer(contact)).data().contactUid, a.uid);
    await signOut(auth);
    await signInWithEmailAndPassword(auth, emailA, password);
    await assert.rejects(getDocFromServer(contact), { code: 'permission-denied' });
  } finally {
    await signOut(auth);
    await terminate(db);
    await deleteApp(app);
  }
});
