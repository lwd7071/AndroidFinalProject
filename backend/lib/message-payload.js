import { createHash } from 'node:crypto';

export function originalPayload(text, replyToId) {
  return createHash('sha256').update(JSON.stringify([text, replyToId ?? null])).digest('hex');
}
