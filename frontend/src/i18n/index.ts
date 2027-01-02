import { createElement, Fragment, type ReactNode } from 'react';

/**
 * The interface in five languages. The English text is the key: `t('Log in')`. The other languages are JSON files from that
 * text to its translation; a text without one is shown in English, and i18n.test.ts fails when one is missing.
 *
 * The language is loaded before the application (main.tsx) and changing it reloads the page. So `t` is a plain function that
 * also works outside components, for example in validation rules and lists of options.
 */
export const LANGUAGES = [
  { code: 'en', name: 'English' },
  { code: 'tr', name: 'Türkçe' },
  { code: 'de', name: 'Deutsch' },
  { code: 'es', name: 'Español' },
  { code: 'fr', name: 'Français' },
] as const;
export type Language = (typeof LANGUAGES)[number]['code'];

const STORAGE_KEY = 'soulm.language';

const DICTIONARIES: Record<Exclude<Language, 'en'>, () => Promise<{ default: Record<string, string> }>> = {
  tr: () => import('./tr.json'),
  de: () => import('./de.json'),
  es: () => import('./es.json'),
  fr: () => import('./fr.json'),
};

let current: Language = 'en';
let dictionary: Readonly<Record<string, string>> = {};

function supported(tag: string | null | undefined): Language | null {
  const code = tag?.slice(0, 2).toLowerCase();
  return LANGUAGES.find((entry) => entry.code === code)?.code ?? null;
}

function stored(): string | null {
  try {
    return localStorage.getItem(STORAGE_KEY);
  } catch {
    return null; // storage is blocked: the browser's language decides
  }
}

/** The saved choice, else the first language of the browser that we have, else English. */
export function preferredLanguage(): Language {
  return supported(stored()) ?? navigator.languages.map(supported).find((code) => code !== null) ?? 'en';
}

export async function loadLanguage(code: Language = preferredLanguage()): Promise<void> {
  dictionary = code === 'en' ? {} : (await DICTIONARIES[code]()).default;
  current = code;
  document.documentElement.lang = code;
}

export function changeLanguage(code: Language): void {
  try {
    localStorage.setItem(STORAGE_KEY, code);
  } catch {
    return;
  }
  window.location.reload();
}

export function language(): Language {
  return current;
}

/** For Intl: the browser's own variant of the language (en-GB, de-AT) when it has one. */
export function locale(): string {
  return navigator.languages.find((tag) => supported(tag) === current) ?? current;
}

type Params = Readonly<Record<string, string | number | null | undefined>>;

function fill(text: string, params: Params): string {
  return text.replace(/\{(\w+)\}/g, (whole, name: string) => (Object.hasOwn(params, name) ? String(params[name] ?? '') : whole));
}

/** Translates a text; `{name}` in it is replaced by the parameter of that name. */
export function t(text: string, params: Params = {}): string {
  return fill(dictionary[text] ?? text, params);
}

/** `plural(3, '1 photo', '{count} photos')`. The dictionary key is both forms with a bar between them. */
export function plural(count: number, one: string, other: string, params: Params = {}): string {
  const [first, second] = (dictionary[`${one}|${other}`] ?? `${one}|${other}`).split('|');
  const single = new Intl.PluralRules(current).select(count) === 'one';
  return fill((single ? first : second) ?? other, { ...params, count: count.toLocaleString(locale()) });
}

/** Like `t`, for sentences with an element in them, such as a link. */
export function rich(text: string, parts: Readonly<Record<string, ReactNode>>): ReactNode {
  const pieces = (dictionary[text] ?? text).split(/\{(\w+)\}/);
  return pieces.map((piece, index) => createElement(Fragment, { key: index }, index % 2 === 1 ? parts[piece] : piece));
}
