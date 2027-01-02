import { useId } from 'react';
import { cx } from '@/utils/cx';
import { changeLanguage, language, LANGUAGES, t, type Language } from '@/i18n';

/** Languages by their own names, so that people find theirs in any language. Choosing one reloads the page. */
export function LanguagePicker({ className }: { className?: string }) {
  const id = useId();
  return (
    <div className={cx('field language-picker', className)}>
      <label htmlFor={id} className="field__label">
        {t('Language')}
      </label>
      <div className="field__control">
        <select id={id} value={language()} onChange={(event) => changeLanguage(event.target.value as Language)}>
        {LANGUAGES.map(({ code, name }) => (
          <option key={code} value={code} lang={code}>
            {name}
          </option>
        ))}
        </select>
      </div>
    </div>
  );
}
