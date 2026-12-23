import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { Modal } from '@/components/common/Modal';
import { PASSWORD_HINT } from '@/features/auth/schemas';
import { checkPhotos } from '@/features/profile/photoRules';
import type { StaffProfile } from '@/types/account';
import { hireStaff, updateStaff, type StaffKind } from './staffApi';
import { EMPTY_STAFF_FORM, staffCreateSchema, staffUpdateSchema, type StaffFormValues } from './staffSchema';

interface StaffAccountDialogProps {
  kind: StaffKind;
  /** null: hire a new account. */
  account: StaffProfile | null;
  open: boolean;
  onClose: () => void;
}

const LABEL: Record<StaffKind, string> = { moderator: 'moderator', manager: 'manager' };

function toForm(account: StaffProfile | null): StaffFormValues {
  if (!account) return EMPTY_STAFF_FORM;
  return {
    firstName: account.firstName ?? '',
    lastName: account.lastName ?? '',
    email: account.email ?? '',
    phone: account.phone ?? '',
    birthDate: account.birthDate ?? '',
    startDate: account.startDate ?? '',
    password: '',
  };
}

/**
 * Hire or edit a moderator or manager (MANAGER only on the server). The photo is optional and replaces the old one.
 * Render it only while open, with a key per account: the form then starts from that account's values when it mounts
 * (resetting in an effect after opening could wipe what the user had already typed).
 */
export function StaffAccountDialog({ kind, account, open, onClose }: StaffAccountDialogProps) {
  const queryClient = useQueryClient();
  const editing = account !== null;
  const [photo, setPhoto] = useState<File | null>(null);
  const [photoProblem, setPhotoProblem] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<StaffFormValues>({
    resolver: zodResolver(editing ? staffUpdateSchema : staffCreateSchema),
    defaultValues: toForm(account),
  });

  const save = useMutation({
    mutationFn: (values: StaffFormValues) => {
      const request = { ...values, birthDate: values.birthDate || null, startDate: values.startDate || null };
      return editing ? updateStaff(kind, account.id, request, photo) : hireStaff(kind, request, photo);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['staff'] });
      onClose();
    },
  });

  function onPhoto(file: File | null) {
    const problem = file ? checkPhotos([file], 1)[0] : undefined;
    setPhotoProblem(problem ?? null);
    setPhoto(problem ? null : file);
  }

  const serverFields: Readonly<Record<string, string>> = save.error instanceof ApiError ? save.error.fieldErrors : {};
  const duplicate = save.error instanceof ApiError && save.error.code === 'DUPLICATE_RESOURCE';
  const photoRefused = save.error instanceof ApiError && save.error.code === 'CONTENT_POLICY_VIOLATION';
  const generalError =
    save.isError && Object.keys(serverFields).length === 0
      ? duplicate
        ? 'That e-mail address or phone number is already used by another account.'
        : photoRefused
          ? "The photo wasn't accepted by the automatic check. Choose another photo."
          : toUserMessage(save.error, `We couldn't save the ${LABEL[kind]}.`)
      : null;

  const title = editing ? `Edit ${LABEL[kind]}` : `Hire a ${LABEL[kind]}`;

  return (
    <Modal open={open} title={title} onClose={onClose} locked={save.isPending}>
      <form className="stack" noValidate onSubmit={handleSubmit((values) => save.mutate(values))}>
        {generalError && <Alert tone="error">{generalError}</Alert>}
        {editing && (
          <p className="form-note">Changing the e-mail address signs this account out everywhere; they then log in with the new address.</p>
        )}
        <div className="form-row">
          <FormField label="First name" autoComplete="off" error={errors.firstName?.message ?? serverFields.firstName} {...register('firstName')} />
          <FormField label="Last name" autoComplete="off" error={errors.lastName?.message ?? serverFields.lastName} {...register('lastName')} />
        </div>
        <FormField label="E-mail" type="email" autoComplete="off" error={errors.email?.message ?? serverFields.email} {...register('email')} />
        <FormField label="Phone" type="tel" autoComplete="off" hint="10 to 15 digits, for example +905551112233." error={errors.phone?.message ?? serverFields.phone} {...register('phone')} />
        <div className="form-row">
          <FormField label="Date of birth (optional)" type="date" error={errors.birthDate?.message ?? serverFields.birthDate} {...register('birthDate')} />
          <FormField label="Start date (optional)" type="date" error={errors.startDate?.message ?? serverFields.startDate} {...register('startDate')} />
        </div>
        {!editing && (
          <FormField
            label="Initial password"
            type="password"
            autoComplete="new-password"
            hint={`${PASSWORD_HINT} Share it with them securely; they can change it after logging in.`}
            error={errors.password?.message ?? serverFields.password}
            {...register('password')}
          />
        )}
        <div className="field">
          <label className="field__label" htmlFor="staff-photo">
            {editing ? 'Replace photo (optional)' : 'Photo (optional)'}
          </label>
          <input id="staff-photo" type="file" accept="image/jpeg,image/png" onChange={(event) => onPhoto(event.target.files?.[0] ?? null)} />
          <span className="field__hint">JPG or PNG, up to 5 MB.</span>
          {photoProblem && <span className="field__error">{photoProblem}</span>}
        </div>
        <div className="modal__actions">
          <Button variant="secondary" onClick={onClose} disabled={save.isPending}>
            Cancel
          </Button>
          <Button type="submit" loading={save.isPending}>
            {editing ? 'Save changes' : 'Hire'}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
