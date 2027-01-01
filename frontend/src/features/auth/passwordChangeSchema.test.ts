import { describe, expect, it } from 'vitest';
import { passwordChangeSchema } from './schemas';

describe('passwordChangeSchema', () => {
  const valid = { oldPassword: 'OldPassword123', newPassword: 'NewPassword1234', confirmPassword: 'NewPassword1234' };

  it('accepts a strong new password that matches its confirmation', () => {
    expect(passwordChangeSchema.safeParse(valid).success).toBe(true);
  });

  it('refuses a weak, mismatched or unchanged new password', () => {
    expect(passwordChangeSchema.safeParse({ ...valid, newPassword: 'short', confirmPassword: 'short' }).success).toBe(false);
    expect(passwordChangeSchema.safeParse({ ...valid, confirmPassword: 'Different12345' }).success).toBe(false);
    expect(passwordChangeSchema.safeParse({ ...valid, newPassword: 'OldPassword123', confirmPassword: 'OldPassword123' }).success).toBe(false);
  });
});
