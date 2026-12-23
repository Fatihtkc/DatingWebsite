import { Link } from 'react-router';
import { Icon } from '@/components/common/Icon';
import { ProductPreview } from '@/components/public/ProductPreview';
import { StockPhoto, STOCK_PHOTO_NOTE } from '@/components/public/StockPhoto';
import { usePageTitle } from '@/hooks/usePageTitle';
import { ROUTES } from '@/routes';

const STEPS = [
  {
    title: 'Build your profile',
    body: 'Add photos and a few details about you and what you are looking for. New profiles are reviewed by a moderator before anyone else sees them.',
  },
  {
    title: 'Look at who is nearby',
    body: 'Choose how far you are willing to go, from 1 km up to 100 km, and browse the people around you.',
  },
  {
    title: 'Talk after a match',
    body: 'Like the people you are curious about. When one of them likes you back, it is a match and you can message each other.',
  },
] as const;

/* What members control and how the service protects them: one list, so nothing is said twice. */
const SAFETY = [
  'Nobody can message you unless you have both liked each other.',
  'You choose the distance, from 1 km to 100 km. Others see how far away you are, never where you live.',
  'Every profile photo is checked before anyone else sees it, and anything that breaks the rules is removed.',
  'Moderators review new profiles before they appear in anyone\u2019s results.',
  'Block anyone at any time. They disappear from your results, and any match with them is removed.',
  'Report a profile, or a photo someone sent you, and a moderator will review it.',
  'Turn notifications for likes, matches and messages on or off separately.',
] as const;

/* Three promises, each true of the product as built (see the safety list for the detail). */
const PROMISES = ['Mutual likes only', 'Reviewed profiles', 'Distance, never your address'] as const;

export function LandingPage() {
  usePageTitle('');

  return (
    <>
      <section className="hero" aria-labelledby="hero-title">
        <div className="container hero__inner">
          <div className="hero__copy">
            <p className="eyebrow">Dating, close to home</p>
            <h1 id="hero-title" className="hero__title">
              Find someone nearby. Talk once you <em>both</em> say yes.
            </h1>
            <p className="hero__lead">
              SoulM shows you people within the distance you choose. Like the ones you are curious about; when they like
              you back, you can message each other.
            </p>
            <div className="hero__actions">
              <Link to={ROUTES.signup} className="btn btn--primary btn--large">
                Create your profile
              </Link>
              <Link to={ROUTES.login} className="btn btn--secondary btn--large">
                I already have an account
              </Link>
            </div>
            <ul className="promises" aria-label="What SoulM promises">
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
            <p className="eyebrow">Three steps</p>
            <h2 id="how-title" className="section__title">
              How SoulM works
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
            <p className="eyebrow eyebrow--on-dark">Safety</p>
            <h2 id="safety-title" className="safety__title">
              You stay in control
            </h2>
            <p className="safety__lead">The rules are built into the app, not left to good intentions.</p>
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
                Your profile takes a few minutes
              </h2>
              <p className="closing__lead">Add a photo, say what you are looking for, and see who is around.</p>
              <Link to={ROUTES.signup} className="btn btn--primary btn--large">
                Create your profile
              </Link>
              <p className="photo-credit photo-credit--on-dark">{STOCK_PHOTO_NOTE}</p>
            </div>
          </div>
        </div>
      </section>
    </>
  );
}
