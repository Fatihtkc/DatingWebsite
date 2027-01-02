import { useMemo, useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { uploadMyImages } from '@/api/userApi';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { PhotoPicker } from '@/components/common/PhotoPicker';
import { checkPhotos, MAX_PHOTOS } from '@/features/profile/photoRules';
import { plural, t } from '@/i18n';

interface PhotosStepProps {
  onFinish: () => void;
}

export function PhotosStep({ onFinish }: PhotosStepProps) {
  const [files, setFiles] = useState<File[]>([]);
  const problems = useMemo(() => checkPhotos(files), [files]);
  const upload = useMutation({ mutationFn: () => uploadMyImages(files) });

  if (upload.isSuccess) {
    const { accepted, rejected } = upload.data;
    return (
      <div className="auth-card">
        {accepted > 0 && <Alert tone="success">{plural(accepted, '1 photo was added.', '{count} photos were added.')}</Alert>}
        {rejected > 0 && (
          <Alert tone="error">
            {plural(
              rejected,
              '1 photo was skipped because it didn’t pass our checks (content rules or file type).',
              '{count} photos were skipped because they didn’t pass our checks (content rules or file type).',
            )}
          </Alert>
        )}
        <p>{t('A moderator looks at each photo before it appears on your profile.')}</p>
        <Button onClick={onFinish}>{t('Continue')}</Button>
      </div>
    );
  }

  return (
    <div className="auth-card">
      <p>
        {t('Add up to {maxPhotos} photos (JPG or PNG, 5 MB each). A moderator looks at each photo before it appears on your profile.', { maxPhotos: MAX_PHOTOS })}
      </p>
      {upload.isError && <Alert tone="error">{toUserMessage(upload.error, t("We couldn't upload your photos. Please try again."))}</Alert>}
      <PhotoPicker
        files={files}
        problems={problems}
        onChange={(next) => {
          upload.reset();
          setFiles(next);
        }}
      />
      <div className="auth-page__actions">
        <Button loading={upload.isPending} disabled={files.length === 0 || problems.length > 0} onClick={() => upload.mutate()}>
          {t('Upload photos')}
        </Button>
        <Button variant="ghost" onClick={onFinish}>
          {t('Skip for now')}
        </Button>
      </div>
    </div>
  );
}
