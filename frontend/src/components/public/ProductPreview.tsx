import { Icon } from '@/components/common/Icon';

/**
 * A still picture of the product for the landing page, drawn with the app's own card, chip, button and
 * message-bubble styles, laid over the hero's stock photo. Everything in it is an invented example (no member, photo or message is real),
 * and the visible caption says so. The drawing is hidden from assistive tech; the caption describes it.
 */
export function ProductPreview() {
  return (
    <figure className="preview">
      <div className="preview__stage" aria-hidden="true">
        <div className="preview__card">
          <span className="preview__tag">Example</span>
          <div className="preview__photo">
            <div className="avatar">
              <span>A</span>
            </div>
            <div className="preview__headline">
              <span className="preview__name">Alex, 29</span>
              <span className="preview__meta">
                <Icon name="pin" className="icon icon--small" />
                About 3 km away
              </span>
            </div>
          </div>
          <div className="preview__body">
            <ul className="chips">
              <li className="chip">Hiking</li>
              <li className="chip">Jazz</li>
              <li className="chip">Cooking</li>
            </ul>
            <div className="preview__actions">
              <span className="btn btn--secondary">
                <span>
                  <Icon name="close" />
                  Pass
                </span>
              </span>
              <span className="btn btn--primary">
                <span>
                  <Icon name="likes" />
                  Like
                </span>
              </span>
            </div>
          </div>
        </div>
        <ul className="preview__chat">
          <li className="bubble bubble--theirs bubble--single">
            <div className="bubble__content">You matched! Say hello.</div>
          </li>
          <li className="bubble bubble--mine bubble--single">
            <div className="bubble__content">Hi! Coffee this week?</div>
          </li>
        </ul>
      </div>
      <figcaption className="preview__caption">
        Example only: how a profile and a first message look in SoulM. Not a real member.
      </figcaption>
    </figure>
  );
}
