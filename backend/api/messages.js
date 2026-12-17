import { waitUntil } from '@vercel/functions';
import { getFirebase } from '../lib/firebase.js';
import { createMessageHandler } from '../lib/messages.js';
import { cloudinaryChatMedia } from '../lib/chat-media.js';
import { checkRateLimit } from '../lib/rate-limit.js';
import { createCallsHandler } from '../lib/calls.js';

const messages = createMessageHandler(getFirebase, console, cloudinaryChatMedia, waitUntil, checkRateLimit);
const calls = createCallsHandler(getFirebase);

export default function handle(request, response) {
  const url = new URL(request.url, 'http://localhost');
  return (url.pathname === '/api/calls' || url.searchParams.get('convoRoute') === 'calls'
    ? calls : messages)(request, response);
}
