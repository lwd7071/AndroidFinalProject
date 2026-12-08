import { getFirebase } from '../lib/firebase.js';
import { createPreferencesHandler } from '../lib/conversation-preferences.js';

export default createPreferencesHandler(getFirebase);
