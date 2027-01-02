import { language, t } from '@/i18n';
/*
 * Emoji for the chat picker. The data is emojibase-data (MIT, en/compact.json), loaded on first use through a
 * dynamic import, so it is a separate chunk that never weighs on the first page load. Only the pure helpers here
 * are tested; the picker component (EmojiPicker.tsx) uses them.
 */

export interface Emoji {
  emoji: string;
  label: string;
  tags: readonly string[];
  group: number;
  order: number;
}

export interface EmojiGroup {
  id: number;
  label: string;
  /** Shown on the category button. */
  icon: string;
}

/** emojibase groups; 2 ("component": skin tones, hair parts) is not offered on its own. */
export const EMOJI_GROUPS: readonly EmojiGroup[] = [
  { id: 0, label: t('Smileys and emotion'), icon: '\u{1F600}' },
  { id: 1, label: t('People and body'), icon: '\u{1F44B}' },
  { id: 3, label: t('Animals and nature'), icon: '\u{1F43B}' },
  { id: 4, label: t('Food and drink'), icon: '\u{1F355}' },
  { id: 5, label: t('Travel and places'), icon: '\u{2708}\u{FE0F}' },
  { id: 6, label: t('Activities'), icon: '\u{26BD}' },
  { id: 7, label: t('Objects'), icon: '\u{1F4A1}' },
  { id: 8, label: t('Symbols'), icon: '\u{2764}\u{FE0F}' },
  { id: 9, label: t('Flags'), icon: '\u{1F3F3}\u{FE0F}' },
];

interface CompactEmoji {
  unicode: string;
  label: string;
  tags?: string[];
  group?: number;
  order?: number;
}

/** Turns emojibase's compact list into the picker's: only offered groups, in emojibase's order. */
export function toEmojiList(data: readonly CompactEmoji[]): Emoji[] {
  const offered = new Set(EMOJI_GROUPS.map((group) => group.id));
  return data
    .filter((entry): entry is CompactEmoji & { group: number } => entry.group !== undefined && offered.has(entry.group))
    .map((entry) => ({ emoji: entry.unicode, label: entry.label, tags: entry.tags ?? [], group: entry.group, order: entry.order ?? Number.MAX_SAFE_INTEGER }))
    .sort((a, b) => a.order - b.order);
}

/**
 * Whether this device's fonts draw the emoji in colour. Newer emoji show as an empty box on older systems (Windows
 * draws the box in black outline only), so those are left out of the picker. Without a canvas (tests) everything is
 * kept.
 */
export function makeEmojiSupportCheck(): (emoji: string) => boolean {
  const canvas = typeof document === 'undefined' ? null : document.createElement('canvas');
  let context: CanvasRenderingContext2D | null = null;
  try {
    context = canvas?.getContext('2d', { willReadFrequently: true }) ?? null;
  } catch {
    context = null;
  }
  if (!canvas || !context) return () => true;
  canvas.width = 20;
  canvas.height = 20;
  const ctx = context;
  ctx.textBaseline = 'top';
  ctx.font = '16px "Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", sans-serif';
  return (emoji) => {
    ctx.clearRect(0, 0, 20, 20);
    ctx.fillText(emoji, 0, 0);
    const pixels = ctx.getImageData(0, 0, 20, 20).data;
    for (let i = 0; i < pixels.length; i += 4) {
      const [r = 0, g = 0, b = 0, a = 0] = [pixels[i], pixels[i + 1], pixels[i + 2], pixels[i + 3]];
      if (a > 0 && (Math.abs(r - g) > 12 || Math.abs(g - b) > 12 || Math.abs(r - b) > 12)) return true; // a coloured pixel
    }
    return false;
  };
}

/** Emoji names to search in the person's language. emojibase has no Turkish, so those names are English. */
const NAMES = {
  en: () => import('emojibase-data/en/compact.json'),
  tr: () => import('emojibase-data/en/compact.json'),
  de: () => import('emojibase-data/de/compact.json'),
  es: () => import('emojibase-data/es/compact.json'),
  fr: () => import('emojibase-data/fr/compact.json'),
};

let cache: Promise<Emoji[]> | null = null;

/**
 * The list, loaded once per page view, without the emoji this device cannot draw. A failed load is not cached, so
 * the next opening tries again.
 */
export function loadEmojis(): Promise<Emoji[]> {
  cache ??= NAMES[language()]().then((module) => {
    const supported = makeEmojiSupportCheck();
    return toEmojiList(module.default as CompactEmoji[]).filter((emoji) => supported(emoji.emoji));
  });
  cache.catch(() => {
    cache = null;
  });
  return cache;
}

/**
 * Emoji whose name or one of whose tags contains every word of the query (case-insensitive). Names that start with
 * the query come first, then tags that do, then the rest, each in emojibase's order. At most `limit` results.
 */
export function searchEmojis(list: readonly Emoji[], query: string, limit = 120): Emoji[] {
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];
  const first = words[0] ?? '';
  const scored: Array<{ emoji: Emoji; score: number }> = [];
  for (const emoji of list) {
    const label = emoji.label.toLowerCase();
    const haystack = [label, ...emoji.tags.map((tag) => tag.toLowerCase())];
    if (!words.every((word) => haystack.some((text) => text.includes(word)))) continue;
    const score = label.startsWith(first) ? 0 : emoji.tags.some((tag) => tag.toLowerCase().startsWith(first)) ? 1 : 2;
    scored.push({ emoji, score });
  }
  return scored.sort((a, b) => a.score - b.score || a.emoji.order - b.emoji.order).slice(0, limit).map((entry) => entry.emoji);
}

const RECENT_KEY = 'soulm.emoji.recent';
export const MAX_RECENT = 24;

/** The emoji this browser used last, newest first. Not sensitive; kept in localStorage. */
export function loadRecentEmojis(): string[] {
  try {
    const parsed: unknown = JSON.parse(window.localStorage.getItem(RECENT_KEY) ?? '[]');
    return Array.isArray(parsed) ? parsed.filter((value): value is string => typeof value === 'string').slice(0, MAX_RECENT) : [];
  } catch {
    return [];
  }
}

/** Moves `emoji` to the front (no duplicates), keeps at most MAX_RECENT, saves and returns the list. */
export function rememberEmoji(emoji: string): string[] {
  const next = [emoji, ...loadRecentEmojis().filter((value) => value !== emoji)].slice(0, MAX_RECENT);
  try {
    window.localStorage.setItem(RECENT_KEY, JSON.stringify(next));
  } catch {
    // not saved; the picker still works
  }
  return next;
}

/** `text` with `insert` put in place of the selection [start, end), and where the caret goes afterwards. */
export function insertAtSelection(text: string, insert: string, start: number, end: number): { text: string; caret: number } {
  const from = Math.max(0, Math.min(start, text.length));
  const to = Math.max(from, Math.min(end, text.length));
  return { text: text.slice(0, from) + insert + text.slice(to), caret: from + insert.length };
}
