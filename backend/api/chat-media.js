import { getFirebase } from '../lib/firebase.js';
import { cloudinaryChatMedia, createChatMediaHandler } from '../lib/chat-media.js';

import { cloudinaryDirectMedia, createSignedMediaHandler } from '../lib/signed-media.js';

const chatMedia = createChatMediaHandler(getFirebase, cloudinaryChatMedia, cloudinaryDirectMedia);
const mediaUpload = createSignedMediaHandler(getFirebase);

export default function handle(request, response) {
  const url = new URL(request.url, 'http://localhost');
  return (url.pathname === '/api/media-upload' || url.searchParams.get('convoRoute') === 'media-upload'
    ? mediaUpload : chatMedia)(request, response);
}
