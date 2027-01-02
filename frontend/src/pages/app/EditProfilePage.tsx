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
      {save.isSuccess && <Alert tone="success">Your profile was saved.</Alert>}
      {showGeneralError && <Alert tone="error">{toUserMessage(save.error, "We couldn't save your profile. Please try again.")}</Alert>}

      <fieldset className="form-group">
        <legend className="form-group__title">Who you are</legend>
        <div className="form-grid">
          <FormField label="First name" autoComplete="given-name" error={err('firstName')} {...register('firstName')} />
          <FormField label="Last name" autoComplete="family-name" error={err('lastName')} {...register('lastName')} />
        </div>
        <p className="form-note">
          Date of birth: {formatDate(profile.birthDate) || 'not set'}. It can&rsquo;t be changed here.
        </p>
        <SelectField label="Gender" options={GENDER_OPTIONS} error={err('gender')} {...register('gender')} />
        <FormField label="Town or city" autoComplete="address-level2" error={err('location')} {...register('location')} />
      </fieldset>

      {/* Saved on its own (PUT /api/users/me/location); saving the profile never changes the location. */}
      <LocationUpdateControl />

      <fieldset className="form-group">
        <legend className="form-group__title">Details</legend>
        <div className="form-grid">
          <FormField label="Height (cm)" inputMode="decimal" error={err('height')} {...register('height')} />
          <SelectField label="Body type" options={BODY_TYPE_OPTIONS} error={err('bodyType')} {...register('bodyType')} />
          <SelectField label="Diet" options={DIET_OPTIONS} error={err('diet')} {...register('diet')} />
          <SelectField label="Smoking" options={SMOKING_OPTIONS} error={err('smoke')} {...register('smoke')} />
          <SelectField label="Alcohol" options={ALCOHOL_OPTIONS} error={err('alcohol')} {...register('alcohol')} />
          <SelectField label="Looking for" options={RELATIONSHIP_OPTIONS} error={err('relationshipType')} {...register('relationshipType')} />
        </div>
      </fieldset>
      <fieldset className="form-group">
        <legend className="form-group__title">In your own words</legend>
        <TextAreaField label="About you" hint="Up to 500 characters." maxLength={500} error={err('shorterBio')} {...register('shorterBio')} />
        <TextAreaField label="Hobbies" hint="Up to 1000 characters." maxLength={1000} error={err('hobbies')} {...register('hobbies')} />
        <FormField label="Favourite music" maxLength={200} error={err('favoriteMusic')} {...register('favoriteMusic')} />
        <TextAreaField label="Typical weekend" hint="Up to 500 characters." maxLength={500} error={err('weekendPlans')} {...register('weekendPlans')} />
      </fieldset>
      <fieldset className="form-group">
        <legend className="form-group__title">Preferences</legend>
        <Alert tone="info">
          The two fields below can&rsquo;t be loaded from the server, so they start empty. <strong>Saving replaces what is stored with what you enter here, and
          leaving them blank clears them.</strong>
        </Alert>
        <FormField label="Age range you are looking for" hint="Free text, for example 28 to 35." maxLength={500} error={err('agePreference')} {...register('agePreference')} />
        <FormField label="How far you would travel" hint="Free text, for example up to 30 km." maxLength={500} error={err('distancePreference')} {...register('distancePreference')} />
      </fieldset>

      <div className="auth-page__actions">
        <Button type="submit" loading={save.isPending}>Save changes</Button>
        <Link to={APP_ROUTES.profile} className="btn btn--ghost">Back to my profile</Link>
      </div>
    </form>
  );
}

export function EditProfilePage() {
  usePageTitle('Edit profile');
  const profile = useQuery({ queryKey: ['my-profile'], queryFn: ({ signal }) => getMyProfile(signal) });

  return (
    <div className="container page page--narrow">
      <h1 className="page__title">Edit profile</h1>
      {profile.isPending ? (
        <LoadingState label="Loading your profile" />
      ) : profile.isError ? (
        <ErrorState error={profile.error} onRetry={() => void profile.refetch()} fallback="We couldn't load your profile." />
      ) : (
        <>
          <EditProfileForm profile={profile.data} />
          <PhotoManager userId={profile.data.id} />
        </>
      )}
    </div>
  );
}
