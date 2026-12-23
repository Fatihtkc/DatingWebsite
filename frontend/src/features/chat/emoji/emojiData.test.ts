import { beforeEach, describe, expect, it } from 'vitest';
import { EMOJI_GROUPS, insertAtSelection, loadEmojis, loadRecentEmojis, MAX_RECENT, rememberEmoji, searchEmojis, toEmojiList, type Emoji } from './emojiData';

const sample: Emoji[] = [
  { emoji: '\u{1F600}', label: 'grinning face', tags: ['face', 'grin'], group: 0, order: 1 },
  { emoji: '\u{1F602}', label: 'face with tears of joy', tags: ['joy', 'laugh', 'tear'], group: 0, order: 3 },
  { emoji: '\u2764\uFE0F', label: 'red heart', tags: ['heart', 'love'], group: 8, order: 1500 },
  { emoji: '\u{1F48C}', label: 'love letter', tags: ['heart', 'letter', 'mail'], group: 8, order: 1400 },
];

describe('toEmojiList', () => {
  it('keeps the offered groups only (no skin-tone components) in emojibase order', () => {
    const list = toEmojiList([
      { unicode: 'b', label: 'second', group: 0, order: 2 },
      { unicode: 'tone', label: 'medium skin tone', group: 2, order: 5 },
      { unicode: 'a', label: 'first', group: 0, order: 1, tags: ['x'] },
      { unicode: 'nogroup', label: 'regional indicator A' },
    ]);
    expect(list.map((emoji) => emoji.emoji)).toEqual(['a', 'b']);
    expect(list[1]?.tags).toEqual([]);
  });

  it('works on the real emojibase data, which has every offered group', async () => {
    const list = await loadEmojis();
    expect(list.length).toBeGreaterThan(1500);
    expect(new Set(list.map((emoji) => emoji.group))).toEqual(new Set(EMOJI_GROUPS.map((group) => group.id)));
    expect(searchEmojis(list, 'red heart')[0]?.emoji).toBe('\u2764\uFE0F');
  });
});

describe('searchEmojis', () => {
  it('matches names and tags, every word, names starting with the query first', () => {
    expect(searchEmojis(sample, 'love').map((emoji) => emoji.label)).toEqual(['love letter', 'red heart']);
    // Both match by a tag starting with "heart": then emojibase order decides.
    expect(searchEmojis(sample, 'heart').map((emoji) => emoji.label)).toEqual(['love letter', 'red heart']);
    expect(searchEmojis(sample, 'JOY face').map((emoji) => emoji.label)).toEqual(['face with tears of joy']);
    expect(searchEmojis(sample, '   ')).toEqual([]);
    expect(searchEmojis(sample, 'zzz')).toEqual([]);
  });
});

describe('recently used emoji', () => {
  beforeEach(() => window.localStorage.clear());

  it('moves a reused emoji to the front without duplicates and keeps a limited list', () => {
    rememberEmoji('a');
    rememberEmoji('b');
    expect(rememberEmoji('a')).toEqual(['a', 'b']);
    for (let i = 0; i < MAX_RECENT + 5; i++) rememberEmoji(`e${i}`);
    expect(loadRecentEmojis()).toHaveLength(MAX_RECENT);
    expect(loadRecentEmojis()[0]).toBe(`e${MAX_RECENT + 4}`);
  });

  it('survives corrupt storage', () => {
    window.localStorage.setItem('soulm.emoji.recent', '{not json');
    expect(loadRecentEmojis()).toEqual([]);
  });
});

describe('insertAtSelection', () => {
  it('inserts at the caret or replaces the selection, and puts the caret after the emoji', () => {
    expect(insertAtSelection('Hi there', '\u{1F600}', 2, 2)).toEqual({ text: 'Hi\u{1F600} there', caret: 4 });
    expect(insertAtSelection('Hi there', '!', 3, 8)).toEqual({ text: 'Hi !', caret: 4 });
    expect(insertAtSelection('', 'x', 5, 9)).toEqual({ text: 'x', caret: 1 });
  });
});
