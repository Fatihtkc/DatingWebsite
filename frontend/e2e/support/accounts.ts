/** Accounts seeded by e2e/stack/seed.sql into the throwaway E2E database. Test-only values. */
export const MANAGER = { email: 'e2e-manager@soulm.test', password: 'E2e-Manager-Pass1', name: 'Mira Manager' };
export const MODERATOR = { email: 'e2e-moderator@soulm.test', password: 'E2e-Moderator-Pass1', name: 'Oscar Moderator' };

const MEMBER_PASSWORD = 'E2e-Member-Pass1';
export const AYLA = { email: 'e2e-ayla@soulm.test', password: MEMBER_PASSWORD, firstName: 'Ayla', name: 'Ayla Demir' };
export const DENIZ = { email: 'e2e-deniz@soulm.test', password: MEMBER_PASSWORD, firstName: 'Deniz', name: 'Deniz Kaya' };
export const KEREM = { email: 'e2e-kerem@soulm.test', password: MEMBER_PASSWORD, firstName: 'Kerem', name: 'Kerem Aksoy' };
export const SELIN = { email: 'e2e-selin@soulm.test', password: MEMBER_PASSWORD, firstName: 'Selin', name: 'Selin Yilmaz' };

export type Account = { email: string; password: string };
