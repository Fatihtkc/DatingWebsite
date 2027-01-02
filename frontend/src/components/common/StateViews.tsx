import type { ReactNode } from 'react';
import { toUserMessage } from '@/api/errors';
import { t } from '@/i18n';
import { Alert } from './Alert';
import { Button } from './Button';

export function LoadingState({ label = t('Loading') }: { label?: string }) {
  return (
    <div className="state" role="status" aria-live="polite">
      <span className="btn__spinner state__spinner" aria-hidden="true" />
      <p>{label}&hellip;</p>
    </div>
  );
}

/** Rows shaped like the list that is loading (people, conversations, notifications), announced once by its label. */
export function ListSkeleton({ label, rows = 4 }: { label: string; rows?: number }) {
  return (
    <div className="skeleton-list" role="status" aria-live="polite">
      <span className="visually-hidden">{label}&hellip;</span>
      {Array.from({ length: rows }, (_, index) => (
        <div key={index} className="skeleton-row" aria-hidden="true">
          <span className="skeleton skeleton-row__avatar" />
          <span className="skeleton-row__text">
            <span className="skeleton skeleton--line" style={{ width: `${55 - index * 6}%` }} />
            <span className="skeleton skeleton--line skeleton--short" />
          </span>
        </div>
      ))}
    </div>
  );
}

export function EmptyState({ title, children, action }: { title: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className="state state--empty">
      <span className="state__mark" aria-hidden="true" />
      <h2 className="state__title">{title}</h2>
      {children && <p>{children}</p>}
      {action}
    </div>
  );
}

export function ErrorState({ error, onRetry, fallback }: { error: unknown; onRetry?: () => void; fallback?: string }) {
  return (
    <div className="state">
      <Alert tone="error">{toUserMessage(error, fallback)}</Alert>
      {onRetry &&  <Button variant="secondary" onClick={onRetry}>{t('Try again')}</Button>}
    </div>
  );
}

export function LoadMore({ hasMore, loading, onClick }: { hasMore: boolean; loading: boolean; onClick: () => void }) {
  if (!hasMore) return null;
  return (
    <div className="load-more">
      <Button variant="secondary" loading={loading} onClick={onClick}>
        {t('Load more')}
      </Button>
    </div>
  );
}
