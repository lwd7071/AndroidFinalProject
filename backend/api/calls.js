import { getFirebase } from '../lib/firebase.js';
import { createCallsHandler } from '../lib/calls.js';

export default createCallsHandler(getFirebase);
