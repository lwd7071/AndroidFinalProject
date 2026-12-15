import { getFirebase } from '../lib/firebase.js';
import { createSignedMediaHandler } from '../lib/signed-media.js';

export default createSignedMediaHandler(getFirebase);
