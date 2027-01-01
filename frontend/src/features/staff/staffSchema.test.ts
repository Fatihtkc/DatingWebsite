import { describe, expect, it } from 'vitest';
import { EMPTY_STAFF_FORM, staffCreateSchema, staffUpdateSchema } from './staffSchema';

const VALID = { firstName: 'Ada', lastName: 'Staff', email: 'ada@example.test', phone: '+90 555 111 2233', birthDate: '1990-01-02', startDate: '', password: 'Password12345' };

function fieldErrors(result: { success: boolean; error?: { issues: ReadonlyArray<{ path: PropertyKey[] }> } }): string[] {
  return result.success ? [] : (result.error?.issues ?? []).map((issue) => String(issue.path[0]));
}

describe('staff account form (mirrors the …CreateDTO / …UpdateDTO rules)', () => {
  it('accepts a complete hire and normalises the phone', () => {
    const result = staffCreateSchema.safeParse(VALID);
    expect(result.success).toBe(true);
    expect(result.success && result.data.phone).toBe('+905551112233');
  });

  it('requires names, e-mail and phone, as the backend does since Phase 9', () => {
    expect(fieldErrors(staffCreateSchema.safeParse(EMPTY_STAFF_FORM))).toEqual(expect.arrayContaining(['firstName', 'lastName', 'email', 'phone', 'password']));
  });

  it('refuses a phone outside 10 to 15 digits and a future start date', () => {
    expect(fieldErrors(staffCreateSchema.safeParse({ ...VALID, phone: '12345' }))).toContain('phone');
    expect(fieldErrors(staffCreateSchema.safeParse({ ...VALID, startDate: '2999-01-01' }))).toContain('startDate');
    expect(fieldErrors(staffCreateSchema.safeParse({ ...VALID, birthDate: '2999-01-01' }))).toContain('birthDate');
  });

  it('needs a strong password to hire, but none to update', () => {
    expect(fieldErrors(staffCreateSchema.safeParse({ ...VALID, password: 'short' }))).toContain('password');
    expect(staffUpdateSchema.safeParse({ ...VALID, password: '' }).success).toBe(true);
  });
});
