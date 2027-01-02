import type { CSSProperties } from 'react';
import { t } from '@/i18n';
import { cx } from '@/utils/cx';

interface StepperProps {
  steps: readonly string[];
  /** Zero-based index of the current step. */
  current: number;
}

/** A real sequence, so the numbering carries meaning. */
export function Stepper({ steps, current }: StepperProps) {
  const progress = { '--progress': `${((current + 1) / Math.max(steps.length, 1)) * 100}%` } as CSSProperties;
  return (
    <nav aria-label={t('Sign-up progress')} className="stepper-nav">
      {/* Narrow screens: one line and a bar instead of the full list (CSS shows one or the other). */}
      <div className="stepper-summary">
        <p className="stepper-summary__text">
          {t('Step {current} of {count}', { current: current + 1, count: steps.length })}
          {steps[current] && <span className="stepper-summary__label"> · {steps[current]}</span>}
        </p>
        <span className="stepper-summary__bar" style={progress} aria-hidden="true" />
      </div>
      <ol className="stepper">
        {steps.map((label, index) => (
          <li
            key={label}
            className={cx('stepper__item', index < current && 'is-done', index === current && 'is-current')}
            aria-current={index === current ? 'step' : undefined}
          >
            <span className="stepper__index" aria-hidden="true">
              {index < current ? '\u2713' : index + 1}
            </span>
            <span className="stepper__label">
              {label}
              {index < current && <span className="visually-hidden"> {t('(completed)')}</span>}
            </span>
          </li>
        ))}
      </ol>
    </nav>
  );
}
