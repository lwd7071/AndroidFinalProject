import { getFirebase } from '../lib/firebase.js';
import { checkRateLimit } from '../lib/rate-limit.js';
import { createGroupsHandler } from '../lib/groups.js';

export default createGroupsHandler(getFirebase, { rateLimiter: checkRateLimit });
