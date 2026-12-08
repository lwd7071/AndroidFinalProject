import { getFirebase } from '../lib/firebase.js';
import { createGroupsHandler } from '../lib/groups.js';

export default createGroupsHandler(getFirebase);
