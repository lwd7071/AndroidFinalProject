import { getFirebase } from '../lib/firebase.js';
import { createMessageActionsHandler } from '../lib/message-actions.js';

export default createMessageActionsHandler(getFirebase);
