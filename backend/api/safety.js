import { getFirebase } from '../lib/firebase.js';
import { checkRateLimit } from '../lib/rate-limit.js';
import { createSafetyHandler } from '../lib/safety.js';

export default createSafetyHandler(getFirebase, { rateLimiter: checkRateLimit });
