/**
 * The token of a password-reset link. Since S9 the backend mails /reset-password#token=...: a fragment is never
 * sent to any server, so the token stays out of access logs, proxies and Referer headers. Links mailed before
 * that carried ?token=..., and they stay valid for 15 minutes, so the query is still read as a fallback.
 */
export function readResetToken(hash: string, search: string): string | null {
  const fromHash = new URLSearchParams(hash.startsWith('#') ? hash.slice(1) : hash).get('token');
  if (fromHash) return fromHash;
  const fromQuery = new URLSearchParams(search).get('token');
  return fromQuery || null;
}
