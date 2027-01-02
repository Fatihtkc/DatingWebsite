import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router';
import { ApiError, toUserMessage } from '@/api/errors';
import { getMyProfile } from '@/api/userApi';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { SelectField } from '@/components/common/SelectField';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { TextAreaField } from '@/components/common/TextAreaField';
import { editProfileSchema, type EditProfileValues } from '@/features/profile/editSchema';
import {
  ALCOHOL_OPTIONS,
  BODY_TYPE_OPTIONS,
  DIET_OPTIONS,
  GENDER_OPTIONS,
  RELATIONSHIP_OPTIONS,
  SMOKING_OPTIONS,
} from '@/features/profile/options';
import { PhotoManager } from '@/features/profile/PhotoManager';
import { updateMyProfile } from '@/features/profile/profileApi';
import { buildUpdateRequest, toEditDefaults } from '@/features/profile/updatePayload';
import { LocationUpdateControl } from '@/features/location/LocationUpdateControl';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import type { UserProfile } from '@/types/user';
import { formatDate } from '@/utils/format';

function EditProfileForm({ profile }: { profile: UserProfile }) {
  const queryClient = useQueryClient();
  const [serverErrors, setServerErrors] = useState<Record<string, string>>({});

  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<EditProfileValues>({ resolver: zodResolver(editProfileSchema), defaultValues: toEditDefaults(profile) });

  const save = useMutation({
    mutationFn: (values: EditProfileValues) => updateMyProfile(profile.id, buildUpdateRequest(profile, values)),
    onSuccess: () => {
      setServerErrors({});
      void queryClient.invalidateQueries({ queryKey: ['my-profile'] });
      void queryClient.invalidateQueries({ queryKey: ['user', profile.id] });
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 400) setServerErrors({ ...error.fieldErrors });
    },
  });

  const err = (field: keyof EditProfileValues) => errors[field]?.message ?? serverErrors[field];
  const showGeneralError = save.isError && Object.keys(serverErrors).length === 0;

  return (
    <form className="panel" noValidate onSubmit={handleSubmit((values) => save.mutate(values))}>
      {save.isSuccess &&  <Alert tone="success">{t('Your profile was saved.')}</Alert>}
      {showGeneralError && <Alert tone="error">{toUserMessage(save.error, t("We couldn't save your profile. Please try again."))}</Alert>}

      <fieldset className="form-group">
        <legend className="form-group__title">{t('Who you are')}</legend>
        <div className="form-grid">
          <FormField label={t('First name')} autoComplete="given-name" error={err('firstName')} {...register('firstName')} />
          <FormField label={t('Last name')} autoComplete="family-name" error={err('lastName')} {...register('lastName')} />
        </div>
        <p className="form-note">
          {t('Date of birth: {date}. It can’t be changed here.', { date: formatDate(profile.birthDate) || t('not set') })}
        </p>
        <SelectField label={t('Gender')} options={GENDER_OPTIONS} error={err('gender')} {...register('gender')} />
        <FormField label={t('Town or city')} autoComplete="address-level2" error={err('location')} {...register('location')} />
      </fieldset>

      {/* Saved on its own (PUT /api/users/me/location); saving the profile never changes the location. */}
      <LocationUpdateControl />

      <fieldset className="form-group">
        <legend className="form-group__title">{t('Details')}</legend>
        <div className="form-grid">
          <FormField label={t('Height (cm)')} inputMode="decimal" error={err('height')} {...register('height')} />
          <SelectField label={t('Body type')} options={BODY_TYPE_OPTIONS} error={err('bodyType')} {...register('bodyType')} />
          <SelectField label={t('Diet')} options={DIET_OPTIONS} error={err('diet')} {...register('diet')} />
          <SelectField label={t('Smoking')} options={SMOKING_OPTIONS} error={err('smoke')} {...register('smoke')} />
          <SelectField label={t('Alcohol')} options={ALCOHOL_OPTIONS} error={err('alcohol')} {...register('alcohol')} />
          <SelectField label={t('Looking for')} options={RELATIONSHIP_OPTIONS} error={err('relationshipType')} {...register('relationshipType')} />
        </div>
      </fieldset>
      <fieldset className="form-group">
        <legend className="form-group__title">{t('In your own words')}</legend>
        <TextAreaField label={t('About you')} hint={t('Up to 500 characters.')} maxLength={500} error={err('shorterBio')} {...register('shorterBio')} />
        <TextAreaField label={t('Hobbies')} hint={t('Up to 1000 characters.')} maxLength={1000} error={err('hobbies')} {...register('hobbies')} />
        <FormField label={t('Favourite music')} maxLength={200} error={err('favoriteMusic')} {...register('favoriteMusic')} />
        <TextAreaField label={t('Typical weekend')} hint={t('Up to 500 characters.')} maxLength={500} error={err('weekendPlans')} {...register('weekendPlans')} />
      </fieldset>

      <div className="auth-page__actions">
        <Button type="submit" loading={save.isPending}>{t('Save changes')}</Button>
        <Link to={APP_ROUTES.profile} className="btn btn--ghost">{t('Back to my profile')}</Link>
      </div>
    </form>
  );
}

export function EditProfilePage() {
  usePageTitle(t('Edit profile'));
  const profile = useQuery({ queryKey: ['my-profile'], queryFn: ({ signal }) => getMyProfile(signal) });

  return (
    <div className="container page page--narrow">
      <h1 className="page__title">{t('Edit profile')}</h1>
      {profile.isPending ? (
        <LoadingState label={t('Loading your profile')} />
      ) : profile.isError ? (
        <ErrorState error={profile.error} onRetry={() => void profile.refetch()} fallback={t("We couldn't load your profile.")} />
      ) : (
        <>
          <EditProfileForm profile={profile.data} />
          <PhotoManager userId={profile.data.id} />
        </>
      )}
    </div>
  );
}
