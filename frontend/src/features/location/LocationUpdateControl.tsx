import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { t } from '@/i18n';
import { useLocationUpdate } from './useLocationUpdate';

interface LocationUpdateControlProps {
  auto?: boolean;
  /**
   * "box": a bordered section (profile editing). "collapsible": a compact disclosure for Discover, closed while all
   * is well and opened by itself when something needs the person's attention (blocked access, a failure).
   */
  variant?: 'box' | 'collapsible';
}

/**
 * "Update my location" with every outcome spelled out. Other people only ever see a distance in whole
 * kilometres, never the position itself.
 */
export function LocationUpdateControl({ auto = false, variant = 'box' }: LocationUpdateControlProps) {
  const location = useLocationUpdate({ auto });
  const busy = location.geoStatus === 'requesting' || location.isSaving;
  const problem =
    location.geoStatus === 'denied'
      ? t('Location access is blocked. Allow it for this site in your browser’s settings, then try again.')
      : location.geoStatus === 'unavailable' || location.geoStatus === 'timeout'
        ? t('We couldn’t work out where you are. Check that location services are on, then try again.')
        : location.geoStatus === 'unsupported'
          ? t('Your browser doesn’t support sharing your location.')
          : location.error
            ? toUserMessage(location.error, t("We couldn't update your location. Please try again later."))
            : null;

  const body = (
    <>
      <p className="location-box__text">{t('SoulM searches from the location you last shared. Other people see a distance in whole kilometres, never where you are.')}</p>
      <Button variant="secondary" loading={busy} disabled={location.geoStatus === 'unsupported'} onClick={location.update}>
        {t('Update my location')}
      </Button>
      {location.isSaved && !busy && (
        <p className="location-box__ok" role="status">
          {t('Location updated.')}
        </p>
      )}
      {problem && (
        <p className="field__error" role="alert">
          {problem}
        </p>
      )}
    </>
  );

  if (variant === 'collapsible') {
    return (
      <details className="control-section" open={problem !== null || undefined}>
        <summary>
          {t('Your location')}
          {location.isSaved && !busy && <span className="control-section__state"> · {t('updated')}</span>}
          {problem && <span className="control-section__state control-section__state--bad"> · {t('needs attention')}</span>}
        </summary>
        <div className="control-section__body">{body}</div>
      </details>
    );
  }

  return (
    <fieldset className="location-box">
      <legend>{t('Your location')}</legend>
      {body}
    </fieldset>
  );
}
