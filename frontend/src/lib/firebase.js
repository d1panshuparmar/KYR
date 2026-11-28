import { initializeApp } from 'firebase/app';
import { getAuth } from 'firebase/auth';

const config = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY,
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID,
  appId: import.meta.env.VITE_FIREBASE_APP_ID,
};

/** null when Firebase is not configured -> the app runs in local dev mode (no sign-in). */
export const auth = config.apiKey ? getAuth(initializeApp(config)) : null;
export const firebaseEnabled = Boolean(auth);
