import { cert, getApps, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { FieldValue, getFirestore } from 'firebase-admin/firestore';
import { getMessaging } from 'firebase-admin/messaging';
import { createMessageHandler } from '../lib/messages.js';

let firebase;

function getFirebase() {
  if (firebase) return firebase;
  const projectId = process.env.FIREBASE_PROJECT_ID;
  const credentials = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!projectId || !credentials) throw new Error('Missing Firebase configuration');
  const account = JSON.parse(credentials);
  if (account.project_id !== projectId) throw new Error('Firebase project mismatch');

  const app = getApps().find(candidate => candidate.name === 'messages')
    ?? initializeApp({ projectId, credential: cert(account) }, 'messages');
  firebase = {
    auth: getAuth(app),
    db: getFirestore(app),
    messaging: () => getMessaging(app),
    serverTimestamp: () => FieldValue.serverTimestamp(),
  };
  return firebase;
}

export default createMessageHandler(getFirebase);
