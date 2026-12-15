import { getFirebase } from '../lib/firebase.js';
import { createProfileAvatarHandler } from '../lib/profile-avatar.js';

export default createProfileAvatarHandler(getFirebase);
