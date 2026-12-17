import { getFirebase } from '../lib/firebase.js';
import { checkRateLimit } from '../lib/rate-limit.js';
import { createUserSearchHandler } from '../lib/user-search.js';

export default createUserSearchHandler(getFirebase, { rateLimiter: checkRateLimit });
