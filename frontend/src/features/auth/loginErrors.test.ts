import { describe, expect, it } from 'vitest';
import { ApiError } from '@/api/errors';
import { loginErrorMessage } from './loginErrors';
import { isRefreshRejected } from './refreshOutcome';

const http = (status: number, code: string | null, message = 'server text') => new ApiError({ kind: 'http', status, code, message });

describe('loginErrorMessage', () => {
  it('maps each Phase 4 login code to its own text', () => {
    expect(loginErrorMessage(http(401, 'INVALID_CREDENTIALS'))).toMatch(/don't match/);
    expect(loginErrorMessage(http(403, 'ACCOUNT_BANNED'))).toMatch(/suspended\. If/);
    expect(loginErrorMessage(new ApiError({ kind: 'http', status: 403, code: 'ACCOUNT_BANNED', message: 'x', reason: 'SCAM' }))).toMatch(/suspended for fraud/);
    expect(loginErrorMessage(new ApiError({ kind: 'http', status: 403, code: 'ACCOUNT_BANNED', message: 'x', reason: 'NEW_ONE' }))).toMatch(/suspended\. If/);
    expect(loginErrorMessage(http(429, 'TOO_MANY_LOGIN_ATTEMPTS'))).toMatch(/15 minutes/);
    expect(loginErrorMessage(http(429, 'RATE_LIMITED'))).toMatch(/Wait a minute/);
  });

  it('never shows server detail for a 5xx', () => {
    expect(loginErrorMessage(http(500, 'INTERNAL_SERVER_ERROR', 'stack trace'))).toBe("We couldn't log you in. Please try again.");
  });

  it('passes other 4xx messages through', () => {
    expect(loginErrorMessage(http(400, 'INVALID_REQUEST', 'The request contains invalid or missing data.'))).toBe(
      'The request contains invalid or missing data.',
    );
  });
});

describe('isRefreshRejected', () => {
  it('treats 401 INVALID_REFRESH_TOKEN (every refused token) as the end of the session', () => {
    expect(isRefreshRejected(http(401, 'INVALID_REFRESH_TOKEN'))).toBe(true);
    expect(isRefreshRejected(http(400, 'VALIDATION_FAILED'))).toBe(true);
  });

  it('keeps the session when the outcome is unknown', () => {
    expect(isRefreshRejected(http(429, 'RATE_LIMITED'))).toBe(false);
    expect(isRefreshRejected(http(500, 'INTERNAL_SERVER_ERROR'))).toBe(false);
    expect(isRefreshRejected(new ApiError({ kind: 'network', message: 'offline' }))).toBe(false);
    expect(isRefreshRejected(new ApiError({ kind: 'timeout', message: 'slow' }))).toBe(false);
  });
});
