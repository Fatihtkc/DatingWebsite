import { useId } from 'react';
import type { Choice } from '@/features/moderation/reasons';

interface ReasonPickerProps<T extends string> {
  legend: string;
  choices: readonly Choice<T>[];
  value: T | null;
  onChange: (value: T) => void;
}

/** One reason out of a fixed list. Nothing is preselected, so every recorded reason was chosen on purpose. */
export function ReasonPicker<T extends string>({ legend, choices, value, onChange }: ReasonPickerProps<T>) {
  const name = useId();
  return (
    <fieldset className="choices">
      <legend className="choices__legend">{legend}</legend>
      {choices.map((choice) => (
        <label key={choice.value} className="choices__option">
          <input type="radio" name={name} value={choice.value} checked={value === choice.value} onChange={() => onChange(choice.value)} />
          {choice.label}
        </label>
      ))}
    </fieldset>
  );
}
