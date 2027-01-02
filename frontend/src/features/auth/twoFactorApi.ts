import { http } from '@/api/axiosInstance';
import type { Role } from '@/types/enums';

/** TwoFactorSetupDTO: the authenticator key as text and as the otpauth URI for a QR code. */
export interface TwoFactorSetup {
  secret: string;
  uri: string;
}

/** TwoFactorStatusDTO. `required`: staff cannot turn it off. */
export interface TwoFactorStatus {
  enabled: boolean;
  required: boolean;
  recoveryCodesLeft: number;
}

/** GET /api/two-factor (any account). */
export async function getTwoFactorStatus(signal?: AbortSignal): Promise<TwoFactorStatus> {
  const { data } = await http.get<TwoFactorStatus>('/api/two-factor', { signal });
  return data;
}

/** POST /api/two-factor/setup (members; staff set it up while logging in). Nothing changes until `enableTwoFactor`. */
export async function beginTwoFactor(): Promise<TwoFactorSetup> {
  const { data } = await http.post<TwoFactorSetup>('/api/two-factor/setup');
  return data;
}

/** POST /api/two-factor/enable: turns it on and returns the recovery codes. 400 INVALID_CODE for a wrong code. */
export async function enableTwoFactor(code: string): Promise<string[]> {
  const { data } = await http.post<{ recoveryCodes: string[] }>('/api/two-factor/enable', { code });
  return data.recoveryCodes;
}

/** POST /api/two-factor/disable (members, 204). `code` may be a recovery code. 400 INVALID_PASSWORD or INVALID_CODE. */
export async function disableTwoFactor(password: string, code: string): Promise<void> {
  await http.post('/api/two-factor/disable', { password, code });
}

/** POST /api/two-factor/recovery-codes: new codes; the old ones stop working. */
export async function replaceRecoveryCodes(code: string): Promise<string[]> {
  const { data } = await http.post<{ recoveryCodes: string[] }>('/api/two-factor/recovery-codes', { code });
  return data.recoveryCodes;
}

/** DELETE /api/admin/two-factor/{accountType}/{id} (MANAGER, 204): for somebody who lost the phone and the recovery codes. */
export async function resetTwoFactor(accountType: Role, id: number): Promise<void> {
  await http.delete(`/api/admin/two-factor/${accountType}/${id}`);
}
