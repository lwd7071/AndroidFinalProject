import { getFirebase } from '../lib/firebase.js';
import { checkRateLimit } from '../lib/rate-limit.js';
import { createUsernameHandler, verifyFirebasePassword } from '../lib/username.js';
import { createUserSearchHandler } from '../lib/user-search.js';

const search = createUserSearchHandler(getFirebase, { rateLimiter: checkRateLimit });
const username = createUsernameHandler(getFirebase, checkRateLimit, verifyFirebasePassword);

export default function handle(request, response) {
  const url = new URL(request.url, 'http://localhost');
  return (url.pathname === '/api/username' || url.searchParams.get('convoRoute') === 'username'
    ? username : search)(request, response);
}
