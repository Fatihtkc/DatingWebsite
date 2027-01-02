import { z } from 'zod';
import { t } from '@/i18n';
import { Alcohol, BodyType, Diet, Gender, RelationshipType, Smoking } from '@/types/enums';
import { calculateAge, parseIsoDate } from '@/utils/date';

export const MIN_AGE = 18;
export const HEIGHT_MIN_CM = 50;
export const HEIGHT_MAX_CM = 250;

const utf8Length = (value: string) => new TextEncoder().encode(value).length;

/**
 * Mirrors UserCreateDTO (12+ characters with a lowercase letter, an uppercase letter and a digit).
 * The 72-byte cap is stricter than the DTO's 128: bcrypt ignores everything past 72 bytes, so
 * longer input is refused instead of being silently truncated.
 * PasswordResetRequest's rules were not supplied; the reset page assumes they match.
 */
export const passwordSchema = z
  .string()
  .min(12, t('Use at least 12 characters.'))
  .regex(/[a-z]/, t('Add a lowercase letter.'))
  .regex(/[A-Z]/, t('Add an uppercase letter.'))
  .regex(/\d/, t('Add a number.'))
  // refine() returns a ZodEffects, which has no .regex(), so it must come last.
  .refine((value) => utf8Length(value) <= 72, t('That password is too long. Shorten it to 72 characters or fewer.'));

export const PASSWORD_HINT = t('At least 12 characters, with an uppercase letter, a lowercase letter and a number.');

/** Form for PasswordChangeRequestDTO {oldPassword, newPassword}: used by members (Settings) and staff. */
export const passwordChangeSchema = z
  .object({
    oldPassword: z.string().min(1, t('Enter your current password.')),
    newPassword: passwordSchema,
    confirmPassword: z.string().min(1, t('Re-enter your new password.')),
  })
  .refine((values) => values.newPassword === values.confirmPassword, { path: ['confirmPassword'], message: t('The two passwords do not match.') })
  .refine((values) => values.newPassword !== values.oldPassword, { path: ['newPassword'], message: t('Choose a password you are not already using.') });
export type PasswordChangeValues = z.infer<typeof passwordChangeSchema>;

export const emailSchema = z
  .string()
  .trim()
  .toLowerCase()
  .min(1, t('Enter your email address.'))
  .max(254, t('That email address is too long.'))
  // zod 4: the format check is its own schema; it runs on the trimmed, lower-cased text once the length checks pass.
  .pipe(z.email(t('Enter a valid email address.')));

export const loginSchema = z.object({
  email: emailSchema,
  password: z.string().min(1, t('Enter your password.')),
});
export type LoginValues = z.infer<typeof loginSchema>;

const name = (tooShort: string) =>
  z
    .string()
    .trim()
    .min(2, tooShort)
    .max(50, t('Use at most 50 characters.'));

export const firstNameSchema = name(t('Enter your first name (at least 2 characters).'));
export const lastNameSchema = name(t('Enter your last name (at least 2 characters).'));

export const accountSchema = z
  .object({
    firstName: firstNameSchema,
    lastName: lastNameSchema,
    username: z
      .string()
      .trim()
      .min(3, t('Choose a username with at least 3 characters.'))
      .max(30, t('Use at most 30 characters.')),
    email: emailSchema,
    confirmEmail: z.string().trim().toLowerCase().min(1, t('Re-enter your email address.')),
    // The backend only requires a past date. 18+ is enforced here and must also be enforced server-side.
    birthDate: z
      .string()
      .min(1, t('Enter your date of birth.'))
      .superRefine((value, ctx) => {
        const date = parseIsoDate(value);
        if (!date || date.year < 1900) {
          ctx.addIssue({ code: 'custom', message: t('Enter a valid date.') });
          return;
        }
        const age = calculateAge(date);
        if (age < 0) ctx.addIssue({ code: 'custom', message: t('Your date of birth cannot be in the future.') });
        else if (age < MIN_AGE) ctx.addIssue({ code: 'custom', message: t('You must be at least {minAge} to join SoulM.', { minAge: MIN_AGE }) });
        else if (age > 120) ctx.addIssue({ code: 'custom', message: t('Enter a valid date.') });
      }),
    password: passwordSchema,
    confirmPassword: z.string().min(1, t('Re-enter your password.')),
  })
  .superRefine((values, ctx) => {
    if (values.email !== values.confirmEmail) {
      ctx.addIssue({ code: 'custom', path: ['confirmEmail'], message: t('The email addresses do not match.') });
    }
    if (values.password !== values.confirmPassword) {
      ctx.addIssue({ code: 'custom', path: ['confirmPassword'], message: t('The passwords do not match.') });
    }
  });
export type AccountValues = z.infer<typeof accountSchema>;

export const codeSchema = z.object({
  code: z.string().trim().regex(/^\d{6}$/, t('Enter the 6-digit code from your email.')),
});

const oneOf = (values: readonly string[]) => (value: string) => values.includes(value);
const optionalChoice = (values: readonly string[]) =>
  z.string().refine((value) => value === '' || oneOf(values)(value), t('Choose one of the options.'));
const optionalText = (max: number) => z.string().trim().max(max, t('Use at most {max} characters.', { max }));

function isValidHeight(raw: string): boolean {
  const trimmed = raw.trim().replace(',', '.');
  if (trimmed === '') return true;
  const value = Number(trimmed);
  return Number.isFinite(value) && value >= HEIGHT_MIN_CM && value <= HEIGHT_MAX_CM;
}

export const profileSchema = z.object({
  gender: z.string().refine(oneOf(Object.values(Gender)), t('Choose an option.')),
  height: z.string().refine(isValidHeight, t('Enter a height between {heightMinCm} and {heightMaxCm} cm.', { heightMinCm: HEIGHT_MIN_CM, heightMaxCm: HEIGHT_MAX_CM })),
  bodyType: optionalChoice(Object.values(BodyType)),
  diet: optionalChoice(Object.values(Diet)),
  smoke: optionalChoice(Object.values(Smoking)),
  alcohol: optionalChoice(Object.values(Alcohol)),
  relationshipType: optionalChoice(Object.values(RelationshipType)),
  location: optionalText(500),
  shorterBio: optionalText(500),
  hobbies: optionalText(1000),
  favoriteMusic: optionalText(200),
  weekendPlans: optionalText(500),
});
export type ProfileValues = z.infer<typeof profileSchema>;

export const EMPTY_PROFILE: ProfileValues = {
  gender: '',
  height: '',
  bodyType: '',
  diet: '',
  smoke: '',
  alcohol: '',
  relationshipType: '',
  location: '',
  shorterBio: '',
  hobbies: '',
  favoriteMusic: '',
  weekendPlans: '',
};
