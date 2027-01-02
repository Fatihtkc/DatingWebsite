import { Link } from 'react-router';
import { LanguagePicker } from '@/components/common/LanguagePicker';
import { TwoFactorSection } from '@/features/auth/TwoFactorSection';
import { ChangePasswordForm } from '@/features/profile/ChangePasswordForm';
import { NotificationSettingsForm } from '@/features/notifications/NotificationSettingsForm';
import { ExportDataSection } from '@/features/profile/ExportDataSection';
import { DeleteAccountSection } from '@/features/profile/DeleteAccountSection';
import { usePageTitle } from '@/hooks/usePageTitle';
import { rich, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';

export function SettingsPage() {
  usePageTitle(t('Settings'));
  return (
    <div className="container page page--narrow">
      <h1 className="page__title">{t('Settings')}</h1>
      <ul className="settings-links">
        <li>
          <Link to={APP_ROUTES.editProfile} className="settings-link">
            <span className="settings-link__title">{t('Edit profile')}</span>
            <span>{t('Your details, location and photos.')}</span>
          </Link>
        </li>
        <li>
          <Link to={APP_ROUTES.blockedUsers} className="settings-link">
            <span className="settings-link__title">{t('Blocked people')}</span>
            <span>{t('See who you have blocked, and unblock them.')}</span>
          </Link>
        </li>
      </ul>
      <section className="settings-section" aria-labelledby="language-heading">
        <h2 id="language-heading" className="profile__heading">
          {t('Language')}
        </h2>
        <div className="panel">
          <p className="form-note">{t('Of this site on this device, and of the emails and notifications we send you.')}</p>
          <LanguagePicker />
        </div>
      </section>
      <NotificationSettingsForm />
      <ChangePasswordForm />
      <TwoFactorSection />
      <ExportDataSection />
      <DeleteAccountSection />
      <p className="form-note">
        {rich('Changing your email is not available here yet. If you forgot your password, you can {link}.', { link: <Link to="/forgot-password">{t('reset it by email')}</Link> })}
      </p>
    </div>
  );
}
