import { z } from 'zod';
import { emailSchema, firstNameSchema, lastNameSchema, passwordSchema } from '@/features/auth/schemas';
import { t } from '@/i18n';
import { parseIsoDate } from '@/utils/date';

/**
 * The staff account form, mirroring ModeratorCreateDTO / ManagerCreateDTO and the …UpdateDTO pair:
 * names 2–50 characters, a valid e-mail (≤ 254), a phone of 10–15 digits with an optional leading "+"
 * (spaces and dashes are removed before sending), a past date of birth and a start date not in the future
 * (both optional). The password (create only) follows the shared password rules.
 */
const optionalDate = (rule: (date: Date) => boolean, message: string) =>
  z.string().refine((value) => {
    if (value === '') return true;
    const parsed = parseIsoDate(value);
    if (!parsed) return false;
    return rule(new Date(parsed.year, parsed.month - 1, parsed.day));
  }, message);

const today = () => {
  const now = new Date();
  return new Date(now.getFullYear(), now.getMonth(), now.getDate());
};

const baseFields = {
  firstName: firstNameSchema,
  lastName: lastNameSchema,
  email: emailSchema,
  phone: z
    .string()
    .trim()
    .min(1, t('Enter a phone number.'))
    .transform((value) => value.replace(/[\s-]/g, ''))
    .refine((value) => /^\+?[0-9]{10,15}$/.test(value), t('Enter 10 to 15 digits, optionally starting with +.')),
  birthDate: optionalDate((date) => date < today(), t('The date of birth must be in the past.')),
  startDate: optionalDate((date) => date <= today(), t('The start date cannot be in the future.')),
};

export const staffCreateSchema = z.object({ ...baseFields, password: passwordSchema });
/** Updates never send a password (the backend has no field for it); the empty form value is ignored. */
export const staffUpdateSchema = z.object({ ...baseFields, password: z.string() });

export type StaffFormValues = z.input<typeof staffCreateSchema>;

export const EMPTY_STAFF_FORM: StaffFormValues = { firstName: '', lastName: '', email: '', phone: '', birthDate: '', startDate: '', password: '' };
