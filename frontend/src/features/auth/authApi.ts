import { z } from 'zod';
import { publicHttp } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { Role } from '@/types/enums';
import type { UserCreateRequest } from '@/types/user';
import type { AuthResult } from './types';
import type { TwoFactorSetup } from './twoFactorApi';

/** JwtResponseDTO: login, signup and refresh all answer with it. Note the access token is called `token`. */
const jwtResponseSchema = z.object({
  id: z.number(),
  username: z.string(),
  token: z.string().min(1),
  role: z.enum(Role),
  recoveryCodes: z.array(z.string()).optional(),
});

/** LoginChallengeDTO: the password was right, but the login has another step. */
const loginChallengeSchema = z.object({ challenge: z.string().min(1), step: z.enum(['TOTP', 'TOTP_SETUP', 'EMAIL_CODE']) });
export type LoginChallenge = z.infer<typeof loginChallengeSchema>;

/** Either the session, or the next step. */
export type LoginAnswer = { result: AuthResult; challenge?: undefined } | { challenge: LoginChallenge; result?: undefined };

function parseLoginAnswer(data: unknown): LoginAnswer {
  const challenge = loginChallengeSchema.safeParse(data);
  return challenge.success ? { challenge: challenge.data } : { result: parseAuthResponse(data) };
}

export function parseAuthResponse(data: unknown): AuthResult {
  const parsed = jwtResponseSchema.safeParse(data);
  if (!parsed.success) {
    throw new ApiError({ kind: 'unknown', message: 'Unexpected response from the server.', cause: parsed.error });
  }
  const { id, username, token, role, recoveryCodes } = parsed.data;
  return { session: { userId: id, role, accountName: username }, accessToken: token, ...(recoveryCodes ? { recoveryCodes } : {}) };
}

/** POST /api/auth/login. Staff and users share this endpoint; `role` in the answer tells them apart. */
export async function login(email: string, password: string, signal?: AbortSignal): Promise<LoginAnswer> {
  const { data } = await publicHttp.post<unknown>('/api/auth/login', { email, password }, { signal });
  return parseLoginAnswer(data);
}

/** POST /api/auth/login/setup: the authenticator key for a login that is at TOTP_SETUP. 401 LOGIN_EXPIRED after ten minutes. */
export async function beginLoginSetup(challenge: string, signal?: AbortSignal): Promise<TwoFactorSetup> {
  const { data } = await publicHttp.post<TwoFactorSetup>('/api/auth/login/setup', { challenge }, { signal });
  return data;
}

/** POST /api/auth/login/verify. Wrong code: 400 INVALID_CODE. Expired or five wrong codes: 401 LOGIN_EXPIRED. */
export async function verifyLogin(challenge: string, code: string, signal?: AbortSignal): Promise<LoginAnswer> {
  const { data } = await publicHttp.post<unknown>('/api/auth/login/verify', { challenge, code }, { signal });
  return parseLoginAnswer(data);
}

/**
 * POST /api/auth/appeal (201): a banned member asks for another look, once per ban. The password is checked like a
 * login (401, 429); 409 ALREADY_APPEALED or NOT_BANNED. The answer comes by e-mail.
 */
export async function appealBan(email: string, password: string, message: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/appeal', { email, password, message }, { signal });
}

/** POST /api/auth/refresh. No body: the HttpOnly cookie is the refresh token. Rotates it, so the old one is dead after this call. */
export async function refresh(signal?: AbortSignal): Promise<AuthResult> {
  const { data } = await publicHttp.post<unknown>('/api/auth/refresh', undefined, { signal });
  return parseAuthResponse(data);
}

/** POST /api/auth/logout (204). Revokes the whole token family and removes the cookie. */
export async function logout(signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/auth/logout', undefined, { signal });
}

/**
 * POST /api/users/check-user `{email, username}`: 200 when both are free, 409 DUPLICATE_RESOURCE naming the first
 * conflict. A JSON body since S9 (2026-12-22), so the address never appears in a URL; the old GET answers 400.
 */
export async function checkUser(email: string, username: string, signal?: AbortSignal): Promise<void> {
  await publicHttp.post('/api/users/check-user', { email, username }, { signal });
}

/** POST /api/users/signup. Answers 200 with a session, so the new account is signed in immediately. */
export async function signup(request: UserCreateRequest, signal?: AbortSignal): Promise<AuthResult> {
  const { data } = await publicHttp.post<unknown>('/api/users/signup', request, { signal });
  return parseAuthResponse(data);
}
