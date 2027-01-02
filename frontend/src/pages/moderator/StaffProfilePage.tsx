import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { ProfileImage } from '@/components/common/ProfileImage';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { TwoFactorSection } from '@/features/auth/TwoFactorSection';
import { useAuth } from '@/features/auth/useAuth';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import type { StaffProfile } from '@/types/account';
import { formatDate, fullName } from '@/utils/format';

interface StaffProfilePageProps {
  /** Loads the signed-in staff member's own record (there is no "me" endpoint, so it is fetched by session id). */
  load: (id: number, signal?: AbortSignal) => Promise<StaffProfile>;
  queryKey: string;
  passwordTo: string;
  /** Sentence about who can change these details. */
  editNote: string;
}

export function StaffProfilePage({ load, queryKey, passwordTo, editNote }: StaffProfilePageProps) {
  usePageTitle(t('My profile'));
  const { state } = useAuth();
  const myId = state.status === 'authenticated' ? state.session.userId : null;
  const profile = useQuery({
    queryKey: ['staff', queryKey, myId],
    queryFn: ({ signal }) => load(myId ?? 0, signal),
    enabled: myId !== null,
  });

  if (profile.isPending) return <div className="container page"><LoadingState label={t('Loading your profile')} /></div>;
  if (profile.isError) {
    return (
      <div className="container page">
        <ErrorState error={profile.error} onRetry={() => void profile.refetch()} fallback={t("We couldn't load your profile.")} />
      </div>
    );
  }

  const me = profile.data;
  const name = fullName(me) || me.email || t('Your profile');
  const rows: ReadonlyArray<readonly [string, string]> = [
    [t('Email'), me.email ?? ''],
    [t('Phone'), me.phone ?? ''],
    [t('Date of birth'), formatDate(me.birthDate)],
    [t('Started'), formatDate(me.startDate)],
  ];

  return (
    <div className="container page page--narrow">
      <h1 className="page__title">{t('My profile')}</h1>
      <div className="staff-card">
        <div className="staff-card__photo">
          <ProfileImage src={me.imageUrl} alt="" initial={name} />
        </div>
        <div>
          <h2 className="profile__heading">{name}</h2>
          <dl className="facts">
            {rows
              .filter(([, value]) => value !== '')
              .map(([label, value]) => (
                <div key={label} className="facts__row">
                  <dt>{label}</dt>
                  <dd>{value}</dd>
                </div>
              ))}
          </dl>
        </div>
      </div>
      <p className="form-note">{editNote}</p>
      <div>
        <Link to={passwordTo} className="btn btn--secondary">
          {t('Change password')}
        </Link>
      </div>
      <TwoFactorSection />
    </div>
  );
}
