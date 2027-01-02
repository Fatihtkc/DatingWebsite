import { Outlet } from 'react-router';
import { PublicFooter } from '@/components/common/PublicFooter';
import { PublicHeader } from '@/components/common/PublicHeader';
import { t } from '@/i18n';

export function PublicLayout() {
  return (
    <>
      <a href="#main" className="skip-link">
        {t('Skip to content')}
      </a>
      <PublicHeader />
      <main id="main" tabIndex={-1}>
        <Outlet />
      </main>
      <PublicFooter />
    </>
  );
}
