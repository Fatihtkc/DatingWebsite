import { Link } from 'react-router';
import { Alert } from '@/components/common/Alert';
import { rich, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';

export type LikeNotice =
  | { kind: 'matched'; userId: number; name: string }
  | { kind: 'liked'; name: string; matchCheckFailed: boolean }
  | { kind: 'already-liked'; name: string }
  | { kind: 'passed'; userId: number; name: string }
  | { kind: 'error'; text: string };

/** Result of a like or a pass, announced politely to assistive technology. */
export function MatchNotice({ notice, onUndoPass }: { notice: LikeNotice | null; onUndoPass?: (userId: number) => void }) {
  return (
    <div aria-live="polite">
      {notice?.kind === 'matched' && (
        <Alert tone="success">{rich('{strong} You can message each other now. {link}', { strong: <strong>{t('It’s a match with {name}!', { name: notice.name })}</strong>, link: <Link to={APP_ROUTES.conversation(notice.userId)}>{t('Say hello')}</Link> })}</Alert>
      )}
      {notice?.kind === 'liked' && (
        <Alert tone="info">
          {t('You liked {name}.', { name: notice.name })}{' '}
          {notice.matchCheckFailed && t('We could not check for a match just now; it will show under Matches if they like you back.')}
        </Alert>
      )}
      {notice?.kind === 'already-liked' &&  <Alert tone="info">{t('You already liked {name}.', { name: notice.name })}</Alert>}
      {notice?.kind === 'passed' && (
        <Alert tone="info">
          {t('You passed on {name}.', { name: notice.name })}{' '}
          {onUndoPass && (
            <button type="button" className="link-button" onClick={() => onUndoPass(notice.userId)}>
              {t('Undo')}
            </button>
          )}
        </Alert>
      )}
      {notice?.kind === 'error' && <Alert tone="error">{notice.text}</Alert>}
    </div>
  );
}
