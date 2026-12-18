import { getFirebase } from '../lib/firebase.js';
import { cloudinaryChatMedia, createChatMediaHandler } from '../lib/chat-media.js';

import { cloudinaryDirectMedia } from '../lib/signed-media.js';

export default createChatMediaHandler(getFirebase, cloudinaryChatMedia, cloudinaryDirectMedia);
