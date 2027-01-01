import { describe, expect, it } from 'vitest';
import { readFirebaseWebConfig } from './firebaseConfig';

const FULL = {
  VITE_FIREBASE_API_KEY: 'api-key',
  VITE_FIREBASE_AUTH_DOMAIN: 'demo.firebaseapp.com',
  VITE_FIREBASE_PROJECT_ID: 'demo',
  VITE_FIREBASE_STORAGE_BUCKET: 'demo.appspot.com',
  VITE_FIREBASE_MESSAGING_SENDER_ID: '1234567890',
  VITE_FIREBASE_APP_ID: '1:1234567890:web:abc',
  VITE_FIREBASE_VAPID_KEY: 'vapid-public-key',
};

describe('readFirebaseWebConfig', () => {
  it('reads every value, trimmed', () => {
    expect(readFirebaseWebConfig({ ...FULL, VITE_FIREBASE_API_KEY: '  api-key  ' })).toEqual({
      apiKey: 'api-key',
      authDomain: 'demo.firebaseapp.com',
      projectId: 'demo',
      storageBucket: 'demo.appspot.com',
      messagingSenderId: '1234567890',
      appId: '1:1234567890:web:abc',
      vapidKey: 'vapid-public-key',
    });
  });

  it.each(['VITE_FIREBASE_API_KEY', 'VITE_FIREBASE_PROJECT_ID', 'VITE_FIREBASE_MESSAGING_SENDER_ID', 'VITE_FIREBASE_APP_ID', 'VITE_FIREBASE_VAPID_KEY'])(
    'turns push off when %s is missing or blank',
    (name) => {
      expect(readFirebaseWebConfig({ ...FULL, [name]: undefined })).toBeNull();
      expect(readFirebaseWebConfig({ ...FULL, [name]: '   ' })).toBeNull();
    },
  );

  it('does not need the optional auth domain and storage bucket', () => {
    const config = readFirebaseWebConfig({ ...FULL, VITE_FIREBASE_AUTH_DOMAIN: '', VITE_FIREBASE_STORAGE_BUCKET: undefined });
    expect(config).not.toBeNull();
    expect(config).not.toHaveProperty('authDomain');
    expect(config).not.toHaveProperty('storageBucket');
  });
});
