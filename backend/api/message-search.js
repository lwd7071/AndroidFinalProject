import { getFirebase } from '../lib/firebase.js';
import { createChatSummaryHandler } from '../lib/chat-summary.js';
import { createSearchHandler } from '../lib/message-search.js';

const search = createSearchHandler(getFirebase);
const summarize = createChatSummaryHandler(getFirebase);

export default function handle(request, response) {
  const url = new URL(request.url ?? '/api/message-search', 'http://localhost');
  return (url.pathname === '/api/chat-summary' || url.searchParams.get('convoRoute') === 'chat-summary'
    ? summarize : search)(request, response);
}
