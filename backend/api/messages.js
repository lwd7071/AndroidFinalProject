import { getFirebase } from '../lib/firebase.js';
import { createMessageHandler } from '../lib/messages.js';
import { cloudinaryChatMedia } from '../lib/chat-media.js';

export default createMessageHandler(getFirebase, console, cloudinaryChatMedia);
