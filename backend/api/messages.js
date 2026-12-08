import { getFirebase } from '../lib/firebase.js';
import { createMessageHandler } from '../lib/messages.js';

export default createMessageHandler(getFirebase);
