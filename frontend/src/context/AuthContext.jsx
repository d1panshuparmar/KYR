import { createContext, useContext, useEffect, useMemo, useState } from 'react';
import {
  onAuthStateChanged, signInWithEmailAndPassword, createUserWithEmailAndPassword,
  signInWithPopup, GoogleAuthProvider, signOut, sendPasswordResetEmail,
} from 'firebase/auth';
import { auth, firebaseEnabled } from '../lib/firebase.js';

const AuthContext = createContext(null);

const DEV_USER = { uid: 'dev-user', email: 'local dev mode', dev: true };

async function getToken() {
  if (!firebaseEnabled || !auth.currentUser) return null;
  return auth.currentUser.getIdToken(); // refreshed automatically by the SDK when near expiry
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(firebaseEnabled ? undefined : DEV_USER); // undefined = loading

  useEffect(() => {
    if (!firebaseEnabled) return undefined;
    return onAuthStateChanged(auth, (u) => setUser(u || null));
  }, []);

  const value = useMemo(() => ({
    user,
    loading: user === undefined,
    signedIn: Boolean(user),
    firebaseEnabled,
    getToken,
    login: (email, password) => signInWithEmailAndPassword(auth, email, password),
    register: (email, password) => createUserWithEmailAndPassword(auth, email, password),
    loginWithGoogle: () => signInWithPopup(auth, new GoogleAuthProvider()),
    resetPassword: (email) => sendPasswordResetEmail(auth, email),
    logout: () => (firebaseEnabled ? signOut(auth) : Promise.resolve()),
  }), [user]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export const useAuth = () => useContext(AuthContext);
