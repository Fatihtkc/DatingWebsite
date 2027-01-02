import { t } from '@/i18n';
import { Alcohol, BodyType, Diet, Gender, RelationshipType, Smoking } from '@/types/enums';

export interface Option<T extends string = string> {
  value: T;
  label: string;
}

function toOptions<T extends string>(labels: Record<T, string>): ReadonlyArray<Option<T>> {
  return (Object.keys(labels) as T[]).map((value) => ({ value, label: labels[value] }));
}

// Record<Enum, string> makes the compiler fail if the backend adds a value and the label is missing here.
export const GENDER_OPTIONS = toOptions<Gender>({ MALE: t('Man'), FEMALE: t('Woman'), OTHER: t('Other') });

export const BODY_TYPE_OPTIONS = toOptions<BodyType>({
  SLIM: t('Slim'),
  AVERAGE: t('Average'),
  ATHLETIC: t('Athletic'),
  HEAVY: t('Larger build'),
  NO_PREFERENCE: t('No preference'),
});

export const DIET_OPTIONS = toOptions<Diet>({
  OMNIVORE: t('Omnivore'),
  VEGETARIAN: t('Vegetarian'),
  VEGAN: t('Vegan'),
  PESCATARIAN: t('Pescatarian'),
  FLEXITARIAN: t('Flexitarian'),
  OTHER: t('Other'),
  NO_PREFERENCE: t('No preference'),
});

export const RELATIONSHIP_OPTIONS = toOptions<RelationshipType>({
  SERIOUS_RELATIONSHIP: t('A serious relationship'),
  CASUAL_DATING: t('Casual dating'),
  FRIENDSHIP: t('Friendship'),
  NO_PREFERENCE: t('No preference'),
});

export const SMOKING_OPTIONS = toOptions<Smoking>({
  NON_SMOKER: t('Non-smoker'),
  OCCASIONAL: t('Occasionally'),
  REGULAR: t('Regularly'),
  TRYING_TO_QUIT: t('Trying to quit'),
  NO_PREFERENCE: t('No preference'),
});

export const ALCOHOL_OPTIONS = toOptions<Alcohol>({
  NEVER: t('Never'),
  SOMETIMES: t('Sometimes'),
  REGULARLY: t('Regularly'),
  NO_PREFERENCE: t('No preference'),
});

export const ROLE_LABEL = { USER: 'member', MODERATOR: 'moderator', MANAGER: 'manager' } as const;

export function optionLabel<T extends string>(options: ReadonlyArray<Option<T>>, value: T | null | undefined): string | null {
  if (!value) return null;
  return options.find((option) => option.value === value)?.label ?? null;
}
