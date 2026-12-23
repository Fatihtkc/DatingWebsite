/**
 * The only place that loads the Firebase SDK. Dynamic imports keep it out of the main bundle: it is fetched
 * only when push is checked or used, never on page load. Kept separate so tests can replace it.
 */
export async function loadFirebaseSdk() {
  const [app, messaging] = await Promise.all([import('firebase/app'), import('firebase/messaging')]);
  return { app, messaging };
}
