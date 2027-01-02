import { Link } from 'react-router';
import { Button } from '@/components/common/Button';
import { Icon } from '@/components/common/Icon';
import { ImageGallery } from '@/components/common/ImageGallery';
import { VerifiedBadge } from '@/components/common/VerifiedBadge';
import { ALCOHOL_OPTIONS, BODY_TYPE_OPTIONS, DIET_OPTIONS, optionLabel, RELATIONSHIP_OPTIONS, SMOKING_OPTIONS } from '@/features/profile/options';
import { rich, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import type { ImageDto, NearbyUser } from '@/types/social';
import { displayName, formatDistance, truncate } from '@/utils/format';

interface DiscoverCardProps {
  user: NearbyUser;
  images: readonly ImageDto[];
  busy: boolean;
  onLike: () => void;
  onPass: () => void;
}

const BIO_EXCERPT = 180;

export function DiscoverCard({ user, images, busy, onLike, onPass }: DiscoverCardProps) {
  const name = displayName(user);
  const age = user.age;
  const distance = formatDistance(user.distance);
  const looking = optionLabel(RELATIONSHIP_OPTIONS, user.relationshipType);
  const facts = [
    user.height ? `${user.height} cm` : null,
    optionLabel(BODY_TYPE_OPTIONS, user.bodyType),
    optionLabel(SMOKING_OPTIONS, user.smoke),
    optionLabel(ALCOHOL_OPTIONS, user.alcohol),
    optionLabel(DIET_OPTIONS, user.diet),
  ].filter((fact): fact is string => fact !== null);

  return (
    <article className="discover-card" aria-labelledby={`discover-${user.id}`}>
      <div className="discover-card__media">
        <ImageGallery images={images} name={name} thumbnails={false} />
        <div className="discover-card__headline">
          <h2 id={`discover-${user.id}`} className="discover-card__name" tabIndex={-1}>
            {age === null ? name : `${name}, ${age}`}
          </h2>
          {user.verified && <VerifiedBadge />}
          {(distance || user.location) && (
            <p className="discover-card__meta">
              <Icon name="pin" className="icon icon--small" />
              {[distance, user.location].filter(Boolean).join(' \u00b7 ')}
            </p>
          )}
        </div>
      </div>
      <div className="discover-card__body">
        {looking && (
          <p className="discover-card__looking">
            <span className="discover-card__label">{t('Looking for')}</span> {looking}
          </p>
        )}
        {user.shorterBio && <p className="discover-card__bio">{truncate(user.shorterBio, BIO_EXCERPT)}</p>}
        {facts.length > 0 && (
          <ul className="chips" aria-label={t('About')}>
            {facts.map((fact) => (
              <li key={fact} className="chip">
                {fact}
              </li>
            ))}
          </ul>
        )}
        <Link to={APP_ROUTES.user(user.id)} className="discover-card__more">
          {rich('View full profile{span}', { span: <span aria-hidden="true"> &rarr;</span> })}
        </Link>
      </div>
      <div className="discover-card__actions">
        <Button variant="secondary" className="btn--large discover-card__pass" onClick={onPass} disabled={busy}>
          <Icon name="close" />
          {t('Pass')}
        </Button>
        <Button className="btn--large discover-card__like" onClick={onLike} loading={busy}>
          <Icon name="likes" />
          {t('Like')}
        </Button>
      </div>
    </article>
  );
}
