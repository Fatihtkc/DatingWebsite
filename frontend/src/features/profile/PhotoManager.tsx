import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { deleteMyImage, getMyImages, orderMyImages, uploadMyImages } from '@/api/userApi';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { PhotoPicker } from '@/components/common/PhotoPicker';
import { ProfileImage } from '@/components/common/ProfileImage';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { ownPhotoStatus } from '@/features/media/images';
import { PHOTO_REASONS, reasonLabel } from '@/features/moderation/reasons';
import { plural, t } from '@/i18n';
import { ModerationStatus } from '@/types/enums';
import type { OwnImage } from '@/types/social';
import { moved } from './photoOrder';
import { checkPhotos, MAX_PHOTOS } from './photoRules';

/** Add, delete and order one's own photos. The first one is the main photo everywhere. */
export function PhotoManager({ userId }: { userId: number }) {
  const queryClient = useQueryClient();
  const own = useQuery({ queryKey: ['my-images'], queryFn: ({ signal }) => getMyImages(signal) });
  const [files, setFiles] = useState<File[]>([]);
  const [deleting, setDeleting] = useState<OwnImage | null>(null);

  const photos = own.data ?? [];
  const used = photos.filter((photo) => photo.moderationStatus !== ModerationStatus.REJECTED).length;
  const room = MAX_PHOTOS - used;
  const problems = useMemo(() => checkPhotos(files, room), [files, room]);

  function refresh() {
    void queryClient.invalidateQueries({ queryKey: ['my-images'] });
    void queryClient.invalidateQueries({ queryKey: ['my-profile'] });
    void queryClient.invalidateQueries({ queryKey: ['user', userId] });
  }

  const upload = useMutation({
    mutationFn: () => uploadMyImages(files),
    onSuccess: () => {
      setFiles([]);
      refresh();
    },
  });
  const remove = useMutation({
    mutationFn: (id: number) => deleteMyImage(id),
    onSuccess: () => {
      setDeleting(null);
      refresh();
    },
  });
  const order = useMutation({
    mutationFn: (ids: number[]) => orderMyImages(ids),
    onSuccess: (next) => {
      queryClient.setQueryData(['my-images'], next);
      refresh();
    },
    onError: () => void own.refetch(),
  });

  const move = (from: number, to: number) => order.mutate(moved(photos.map((photo) => photo.id), from, to));

  return (
    <section className="edit-section" aria-labelledby="photos-heading">
      <h2 id="photos-heading" className="profile__heading">
        {t('Photos')}
      </h2>
      <p className="form-note">
        {t('Up to {maxPhotos} photos, JPG or PNG, 5 MB each. The first one is your main photo. Only you can see a new photo until a moderator has approved it.', { maxPhotos: MAX_PHOTOS })}
      </p>
      {own.isPending ? (
        <LoadingState label={t('Loading your photos')} />
      ) : own.isError ? (
        <ErrorState error={own.error} onRetry={() => void own.refetch()} fallback={t("We couldn't load your photos.")} />
      ) : photos.length === 0 ? (
        <p className="form-note">{t('You have no photos yet.')}</p>
      ) : (
        <ol className="own-photos">
          {photos.map((photo, index) => {
            const status = ownPhotoStatus(photo.moderationStatus);
            const reason = reasonLabel(PHOTO_REASONS, photo.rejectionReason);
            const position = index + 1;
            return (
              <li key={photo.id} className="own-photo">
                <div className="photo-grid__item">
                  {photo.imageUrl ? (
                    <ProfileImage src={photo.imageUrl} alt={t('Your photo {index} of {count}', { index: index + 1, count: photos.length })} initial="" />
                  ) : (
                    <span className="form-note">{t('Removed by a moderator')}</span>
                  )}
                  {index === 0 && !status &&  <span className="badge badge--ok">{t('Main photo')}</span>}
                  {status && <span className={photo.moderationStatus === 'PENDING' ? 'badge badge--wait' : 'badge badge--bad'}>{status}</span>}
                </div>
                {reason && <p className="form-note">{reason}</p>}
                <div className="own-photo__actions">
                  <button type="button" className="btn btn--ghost" aria-label={t('Move photo {position} earlier', { position })} disabled={index === 0 || order.isPending} onClick={() => move(index, index - 1)}>
                    &larr;
                  </button>
                  <button
                    type="button"
                    className="btn btn--ghost"
                    aria-label={t('Move photo {position} later', { position })}
                    disabled={index === photos.length - 1 || order.isPending}
                    onClick={() => move(index, index + 1)}
                  >
                    &rarr;
                  </button>
                  {index > 0 && !reason && photo.imageUrl && (
                    <Button variant="ghost" disabled={order.isPending} aria-label={t('Make photo {position} the main photo', { position })} onClick={() => move(index, 0)}>
                      {t('Make main')}
                    </Button>
                  )}
                  <Button variant="ghost" aria-label={t('Delete photo {position}', { position })} onClick={() => setDeleting(photo)}>
                    {t('Delete')}
                  </Button>
                </div>
              </li>
            );
          })}
        </ol>
      )}
      {order.isError && <Alert tone="error">{toUserMessage(order.error, t("We couldn't change the order."))}</Alert>}

      {upload.isSuccess && (
        <Alert tone="success">
          {plural(upload.data.accepted, '1 photo was added.', '{count} photos were added.')}{' '}
          {upload.data.rejected > 0 && t('{count} could not be used (content rules or file type).', { count: upload.data.rejected })}
        </Alert>
      )}
      {upload.isError && <Alert tone="error">{toUserMessage(upload.error, t("We couldn't upload your photos."))}</Alert>}
      {own.isSuccess && room <= 0 && files.length === 0 ? (
        <p className="form-note">{t('You have {maxPhotos} photos. Delete one to add another.', { maxPhotos: MAX_PHOTOS })}</p>
      ) : (
        <PhotoPicker
          files={files}
          problems={problems}
          onChange={(next) => {
            upload.reset();
            setFiles(next);
          }}
          label={t('Choose photos to add')}
        />
      )}
      {files.length > 0 && (
        <div>
          <Button loading={upload.isPending} disabled={problems.length > 0 || !own.isSuccess} onClick={() => upload.mutate()}>
            {plural(files.length, 'Add photo', 'Add {count} photos')}
          </Button>
        </div>
      )}

      <ConfirmDialog
        open={deleting !== null}
        title={t('Delete this photo?')}
        confirmLabel={t('Delete photo')}
        destructive
        busy={remove.isPending}
        error={remove.isError ? toUserMessage(remove.error, t("We couldn't delete the photo.")) : null}
        onConfirm={() => {
          if (deleting) remove.mutate(deleting.id);
        }}
        onCancel={() => {
          if (!remove.isPending) {
            setDeleting(null);
            remove.reset();
          }
        }}
      >
        <p>{t('It is removed from your profile for good. Your other photos stay.')}</p>
      </ConfirmDialog>
    </section>
  );
}
