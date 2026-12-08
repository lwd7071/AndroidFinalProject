import { getFirebase } from '../lib/firebase.js';
import { createSearchHandler } from '../lib/message-search.js';

export default createSearchHandler(getFirebase);
