import { cert, getApps, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { FieldPath, FieldValue, getFirestore, initializeFirestore } from 'firebase-admin/firestore';
import { getMessaging } from 'firebase-admin/messaging';
const clients = new Map();

export function getFirebase({ preferRest = false } = {}) {
  const name = preferRest ? 'messages-rest' : 'messages';
  if (clients.has(name)) return clients.get(name);
  const projectId = process.env.FIREBASE_PROJECT_ID;
  const credentials = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!projectId || !credentials) throw new Error('Missing Firebase configuration');
  const account = JSON.parse(credentials);
  if (account.project_id !== projectId) throw new Error('Firebase project mismatch');

  const app = getApps().find(candidate => candidate.name === name)
    ?? initializeApp({ projectId, credential: cert(account) }, name);
  const firebase = {
    auth: getAuth(app),
    db: preferRest ? initializeFirestore(app, { preferRest: true }) : getFirestore(app),
    messaging: () => getMessaging(app),
    documentId: () => FieldPath.documentId(),
    serverTimestamp: () => FieldValue.serverTimestamp(),
  };
  clients.set(name, firebase);
  return firebase;
}
