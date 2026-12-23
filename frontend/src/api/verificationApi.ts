import { TokenType } from '@/types/enums';
import { publicHttp } from './axiosInstance';

/*
 * VerificationController (/api/auth). All responses are plain-text strings the UI does not display.
 * Every /api/auth/** path is public (SecurityConfig permitAll). Too many code requests answer
 * 429 TOO_MANY_REQUESTS in the standard error body (Phase 4; it used to be a 500).
 */

/**
 * POST /api/auth/send-verification {email}: sends a 6-digit code, valid 10 minutes. Backend cooldown: 60 s per
 * email, 3 per 10 min, 10 per 24 h. S9: the address travels in the body, never in the URL (access logs).
 */
export async function sendVerificationCode(email: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/send-verification', { email }, { signal });
}

/**
 * POST /api/auth/verify {email, otp}. Max 5 attempts per code. Wrong, expired and exhausted codes all fail with
 * the same INVALID_OTP error; a code that is not six digits is 400 VALIDATION_FAILED. S9: body only.
 */
export async function verifyOtp(email: string, otp: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/verify', { email, otp }, { signal });
}

/** Always succeeds for well-formed input, whether or not the account exists (3 per 15 min per email). */
export async function requestPasswordReset(email: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/forgot-password', { email }, { signal });
}

/**
 * POST /api/auth/validate {token, type}: resolves if the token is valid; rejects with a 400 if it is invalid,
 * expired or already used. S9: it was GET ?token=, which put the token in access logs.
 */
export async function validateResetToken(token: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/validate', { token, type: TokenType.PASSWORD_RESET }, { signal });
}

/** Also revokes every refresh token of the account, so the person is signed out on all devices. */
export async function resetPassword(token: string, newPassword: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/reset-password', { token, newPassword }, { signal });
}
