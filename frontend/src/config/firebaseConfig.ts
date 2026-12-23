/** The Firebase Web App settings the browser SDK needs for FCM, plus the Web Push (VAPID) public key. */
export interface FirebaseWebConfig {
  apiKey: string;
  authDomain?: string;
  projectId: string;
  storageBucket?: string;
  messagingSenderId: string;
  appId: string;
  vapidKey: string;
}

type Source = Partial<Record<string, string | boolean | undefined>>;

function read(source: Source, name: string): string | undefined {
  const value = source[name];
  return typeof value === 'string' && value.trim() !== '' ? value.trim() : undefined;
}

/**
 * Reads the VITE_FIREBASE_* values. Returns null when a value FCM needs is missing, so the app runs without
 * push instead of failing: push is an optional feature.
 */
export function readFirebaseWebConfig(source: Source): FirebaseWebConfig | null {
  const apiKey = read(source, 'VITE_FIREBASE_API_KEY');
  const projectId = read(source, 'VITE_FIREBASE_PROJECT_ID');
  const messagingSenderId = read(source, 'VITE_FIREBASE_MESSAGING_SENDER_ID');
  const appId = read(source, 'VITE_FIREBASE_APP_ID');
  const vapidKey = read(source, 'VITE_FIREBASE_VAPID_KEY');
  if (!apiKey || !projectId || !messagingSenderId || !appId || !vapidKey) return null;

  const config: FirebaseWebConfig = { apiKey, projectId, messagingSenderId, appId, vapidKey };
  const authDomain = read(source, 'VITE_FIREBASE_AUTH_DOMAIN');
  const storageBucket = read(source, 'VITE_FIREBASE_STORAGE_BUCKET');
  if (authDomain) config.authDomain = authDomain;
  if (storageBucket) config.storageBucket = storageBucket;
  return config;
}
