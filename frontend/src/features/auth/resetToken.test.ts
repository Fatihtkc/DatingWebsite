import { describe, expect, it } from 'vitest';
import { readResetToken } from './resetToken';

describe('readResetToken (S9)', () => {
  it('reads the token from the fragment, which never reaches a server', () => {
    expect(readResetToken('#token=abc-123', '')).toBe('abc-123');
  });

  it('still reads an older link that carried it in the query', () => {
    expect(readResetToken('', '?token=old-1')).toBe('old-1');
  });

  it('prefers the fragment when both are there', () => {
    expect(readResetToken('#token=new', '?token=old')).toBe('new');
  });

  it('is null without a token', () => {
    expect(readResetToken('', '')).toBeNull();
    expect(readResetToken('#token=', '?token=')).toBeNull();
    expect(readResetToken('#other=1', '?x=2')).toBeNull();
  });
});
