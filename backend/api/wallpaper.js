import { getFirebase } from '../lib/firebase.js';
import { cloudinaryWallpaper } from '../lib/cloudinary-wallpaper.js';
import { createWallpaperHandler } from '../lib/wallpaper.js';

export default createWallpaperHandler(getFirebase, cloudinaryWallpaper);
