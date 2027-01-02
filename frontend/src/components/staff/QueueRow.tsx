import { Link } from 'react-router';
import { toUserMessage } from '@/api/errors';
import { t } from '@/i18n';

interface QueueRowProps {
  title: string;
  to: string;
  count: number | undefined;
  error: unknown;
}

/** One line of a staff overview: what is waiting, how many, and a link to the list (the whole row is clickable). */
export function QueueRow({ title, to, count, error }: QueueRowProps) {
  return (
    <li className={count ? 'queue-row has-items' : 'queue-row'}>
      <h2 className="queue-row__title">
        <Link to={to} className="queue-row__link">
          {title}
        </Link>
      </h2>
      <p className="queue-row__count" aria-live="polite">
        {error ? '\u2013' : count === undefined ? '\u2026' : count}
      </p>
      {error ? <p className="field__error queue-row__error">{toUserMessage(error, t("Couldn't load."))}</p> : null}
    </li>
  );
}
