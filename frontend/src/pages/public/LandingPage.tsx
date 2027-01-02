import { Link } from 'react-router';
import { Icon } from '@/components/common/Icon';
import { ProductPreview } from '@/components/public/ProductPreview';
import { StockPhoto, STOCK_PHOTO_NOTE } from '@/components/public/StockPhoto';
import { usePageTitle } from '@/hooks/usePageTitle';
import { rich, t } from '@/i18n';
import { ROUTES } from '@/routes';

const STEPS = [
  {
    title: t('Build your profile'),
    body: t('Add photos and a few details about you and what you are looking for. New profiles are reviewed by a moderator before anyone else sees them.'),
  },
  {
    title: t('Look at who is nearby'),
    body: t('Choose how far you are willing to go, from 1 km up to 100 km, and browse the people around you.'),
  },
  {
    title: t('Talk after a match'),
    body: t('Like the people you are curious about. When one of them likes you back, it is a match and you can message each other.'),
  },
] as const;

/* What members control and how the service protects them: one list, so nothing is said twice. */
const SAFETY = [
  t('Nobody can message you unless you have both liked each other.'),
  t('You choose the distance, from 1 km to 100 km. Others see how far away you are, never where you live.'),
  t('Every profile photo is checked before anyone else sees it, and anything that breaks the rules is removed.'),
  t('Moderators review new profiles before they appear in anyone’s results.'),
  t('Block anyone at any time. They disappear from your results, and any match with them is removed.'),
  t('Report a profile, or a photo someone sent you, and a moderator will review it.'),
  t('Turn notifications for likes, matches and messages on or off separately.'),
] as const;

/* Three promises, each true of the product as built (see the safety list for the detail). */
const PROMISES = [t('Mutual likes only'), t('Reviewed profiles'), t('Distance, never your address')] as const;

export function LandingPage() {
  usePageTitle('');

  return (
    <>
      <section className="hero" aria-labelledby="hero-title">
        <div className="container hero__inner">
          <div className="hero__copy">
            <p className="eyebrow">{t('Dating, close to home')}</p>
            <h1 id="hero-title" className="hero__title">
              {rich('Find someone nearby. Talk once you {em} say yes.', { em: <em>{t('both')}</em> })}
            </h1>
            <p className="hero__lead">
              {t('SoulM shows you people within the distance you choose. Like the ones you are curious about; when they like you back, you can message each other.')}
            </p>
            <div className="hero__actions">
              <Link to={ROUTES.signup} className="btn btn--primary btn--large">
                {t('Create your profile')}
              </Link>
              <Link to={ROUTES.login} className="btn btn--secondary btn--large">
                {t('I already have an account')}
              </Link>
            </div>
            <ul className="promises" aria-label={t('What SoulM promises')}>
              {PROMISES.map((promise) => (
                <li key={promise}>
                  <Icon name="check" className="icon icon--small" />
                  {promise}
                </li>
              ))}
            </ul>
          </div>
          <div className="hero__visual">
            <figure className="hero__photo">
              <StockPhoto name="hero" priority sizes="(min-width: 56rem) 34rem, 92vw" />
              <figcaption className="photo-credit photo-credit--on-photo">{STOCK_PHOTO_NOTE}</figcaption>
            </figure>
            <div className="hero__preview">
              <ProductPreview />
            </div>
          </div>
        </div>
      </section>

      <section className="section story" aria-labelledby="how-title">
        <div className="container story__inner">
          <figure className="story__photo">
            <StockPhoto name="story" sizes="(min-width: 56rem) 30rem, 92vw" />
            <figcaption className="photo-credit">{STOCK_PHOTO_NOTE}</figcaption>
          </figure>
          <div className="story__copy">
            <p className="eyebrow">{t('Three steps')}</p>
            <h2 id="how-title" className="section__title">
              {t('How SoulM works')}
            </h2>
            <ol className="steps">
              {STEPS.map((step) => (
                <li key={step.title} className="steps__item">
                  <h3 className="steps__title">{step.title}</h3>
                  <p>{step.body}</p>
                </li>
              ))}
            </ol>
          </div>
        </div>
      </section>

      <section className="safety" aria-labelledby="safety-title">
        <div className="container safety__inner">
          <div className="safety__intro">
            <p className="eyebrow eyebrow--on-dark">{t('Safety')}</p>
            <h2 id="safety-title" className="safety__title">
              {t('You stay in control')}
            </h2>
            <p className="safety__lead">{t('The rules are built into the app, not left to good intentions.')}</p>
          </div>
          <ul className="safety__list">
            {SAFETY.map((item) => (
              <li key={item}>{item}</li>
            ))}
          </ul>
        </div>
      </section>

      <section className="section" aria-labelledby="cta-title">
        <div className="container">
          <div className="closing">
            <StockPhoto name="closing" decorative className="closing__photo" sizes="(min-width: 74rem) 70rem, 100vw" />
            <div className="closing__content">
              <h2 id="cta-title" className="section__title">
                {t('Your profile takes a few minutes')}
              </h2>
              <p className="closing__lead">{t('Add a photo, say what you are looking for, and see who is around.')}</p>
              <Link to={ROUTES.signup} className="btn btn--primary btn--large">
                {t('Create your profile')}
              </Link>
              <p className="photo-credit photo-credit--on-dark">{STOCK_PHOTO_NOTE}</p>
            </div>
          </div>
        </div>
      </section>
    </>
  );
}
