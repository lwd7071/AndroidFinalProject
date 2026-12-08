import { getFirebase } from '../lib/firebase.js';
import { createAppearanceHandler } from '../lib/appearance.js';

export default createAppearanceHandler(getFirebase);
