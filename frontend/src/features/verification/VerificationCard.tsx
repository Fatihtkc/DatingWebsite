import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { VerifiedBadge } from '@/components/common/VerifiedBadge';
import { rich, t } from '@/i18n';
import { SelfieCapture } from './SelfieCapture';
import { POSES, REJECTION_TEXTS } from './texts';
import { getMyVerification, startVerification, submitSelfie, type Verification } from './verificationApi';

const KEY = ['my-verification'];

/** The member's own verification: a pose from the server, a selfie in it, then a moderator's answer. */
export function VerificationCard() {
  const queryClient = useQueryClient();
  const current = useQuery({ queryKey: KEY, queryFn: ({ signal }) => getMyVerification(signal) });
  const keep = (data: Verification) => queryClient.setQueryData(KEY, data);
  const start = useMutation({ mutationFn: startVerification, onSuccess: keep });
  const submit = useMutation({
    mutationFn: submitSelfie,
    onSuccess: keep,
    onError: (error) => {
      // The pose is too old: back to the start, where a new one is given.
      if (error instanceof ApiError && error.code === 'VERIFICATION_NOT_STARTED' && current.data) keep({ ...current.data, status: null, pose: null });
    },
  });

  // An extra: the profile page works without it.
  if (!current.data) return null;
  const { verified, status, pose, rejectionReason } = current.data;
  const problem = submit.error ?? start.error;

  return (
    <section className="profile__section verification" aria-labelledby="verification-heading">
      <h2 id="verification-heading" className="profile__heading">
        {t('Profile verification')}
      </h2>
      {verified ? (
        <p>
          <VerifiedBadge />{' '}{t('Your photos are confirmed. Other members see this badge. It goes away if you delete all your photos.')}
        </p>
      ) : status === 'PENDING' ? (
        <p role="status">
          {rich('{span} A moderator will compare your selfie with your photos. We tell you as soon as it is done.', { span: <span className="badge badge--wait">{t('Under review')}</span> })}
        </p>
      ) : status === 'STARTED' && pose ? (
        <>
          <p>
            {rich('{strong} Take the selfie now: this pose is valid for 15 minutes.', { strong: <strong>{POSES[pose]}.</strong> })}
          </p>
          <SelfieCapture key={pose} busy={submit.isPending} onUse={(selfie) => submit.mutate(selfie)} />
          <Button variant="ghost" onClick={() => start.mutate()} loading={start.isPending} disabled={submit.isPending}>
            {t('Get a different pose')}
          </Button>
        </>
      ) : (
        <>
          {status === 'REJECTED' && (
            <Alert tone="info">
              {t('We couldn’t verify your last selfie.')} {rejectionReason && REJECTION_TEXTS[rejectionReason]} {t('You can try again.')}
            </Alert>
          )}
          <p>
            {t('Show others that your photos are really you. We ask for a selfie in a certain pose, and a moderator compares it with your photos. Only our staff can see the selfie, and it is deleted after the decision.')}
          </p>
          <Button onClick={() => start.mutate()} loading={start.isPending}>
            {t('Verify my profile')}
          </Button>
        </>
      )}
      {problem && <Alert tone="error">{toUserMessage(problem, t("That didn't work. Please try again."))}</Alert>}
    </section>
  );
}
