import { z } from 'zod';
import { firstNameSchema, lastNameSchema, profileSchema } from '@/features/auth/schemas';

/** The sign-up profile fields plus the two names, which can be edited here. */
export const editProfileSchema = profileSchema.extend({
  firstName: firstNameSchema,
  lastName: lastNameSchema,
});
export type EditProfileValues = z.infer<typeof editProfileSchema>;
