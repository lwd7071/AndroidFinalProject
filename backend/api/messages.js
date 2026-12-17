import { waitUntil } from '@vercel/functions';
import { getFirebase } from '../lib/firebase.js';
import { createMessageHandler } from '../lib/messages.js';
import { cloudinaryChatMedia } from '../lib/chat-media.js';
import { checkRateLimit } from '../lib/rate-limit.js';

export default createMessageHandler(getFirebase, console, cloudinaryChatMedia, waitUntil, checkRateLimit);
