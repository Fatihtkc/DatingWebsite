import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { t } from '@/i18n';
import { EMOJI_GROUPS, loadEmojis, loadRecentEmojis, rememberEmoji, searchEmojis, type Emoji } from './emojiData';

const COLUMNS = 8;
const RECENT = -1;

interface EmojiPickerProps {
  /** Called with the chosen emoji; the picker stays open so several can be added. */
  onPick: (emoji: string) => void;
  disabled?: boolean;
}

/**
 * The chat's emoji button and panel. No library: emojibase data (loaded on first opening), categories, search over
 * names and tags, the emoji used last on this browser. Keyboard: the arrow keys, Home and End move through the
 * grid (one tab stop); Enter or Space adds; Escape closes and returns focus to the button.
 */
export function EmojiPicker({ onPick, disabled }: EmojiPickerProps) {
  const [open, setOpen] = useState(false);
  const [emojis, setEmojis] = useState<Emoji[] | null>(null);
  const [failed, setFailed] = useState(false);
  const [query, setQuery] = useState('');
  const [group, setGroup] = useState<number>(() => (loadRecentEmojis().length > 0 ? RECENT : 0));
  const [recent, setRecent] = useState<string[]>(loadRecentEmojis);
  const [active, setActive] = useState(0);
  const panelId = useId();
  const toggleRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const gridRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open || emojis) return;
    let cancelled = false;
    setFailed(false);
    loadEmojis().then(
      (list) => !cancelled && setEmojis(list),
      () => !cancelled && setFailed(true),
    );
    return () => {
      cancelled = true;
    };
  }, [open, emojis]);

  // Close on a click outside the panel and its button.
  useEffect(() => {
    if (!open) return;
    function onPointerDown(event: PointerEvent) {
      const target = event.target as Node;
      if (!panelRef.current?.contains(target) && !toggleRef.current?.contains(target)) setOpen(false);
    }
    document.addEventListener('pointerdown', onPointerDown);
    return () => document.removeEventListener('pointerdown', onPointerDown);
  }, [open]);

  const byLabel = useMemo(() => new Map((emojis ?? []).map((emoji) => [emoji.emoji, emoji])), [emojis]);
  const shown: Emoji[] = useMemo(() => {
    if (!emojis) return [];
    if (query.trim()) return searchEmojis(emojis, query);
    if (group === RECENT) return recent.map((value) => byLabel.get(value) ?? { emoji: value, label: value, tags: [], group: -1, order: 0 });
    return emojis.filter((emoji) => emoji.group === group);
  }, [emojis, query, group, recent, byLabel]);

  useEffect(() => setActive(0), [query, group]);

  function close() {
    setOpen(false);
    toggleRef.current?.focus();
  }

  function pick(emoji: string) {
    onPick(emoji);
    setRecent(rememberEmoji(emoji));
  }

  function focusCell(index: number) {
    const next = Math.max(0, Math.min(index, shown.length - 1));
    setActive(next);
    gridRef.current?.querySelectorAll<HTMLButtonElement>('button')[next]?.focus();
  }

  function onGridKey(event: KeyboardEvent<HTMLDivElement>) {
    const moves: Record<string, number> = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: COLUMNS, ArrowUp: -COLUMNS };
    const move = moves[event.key];
    if (move !== undefined) {
      event.preventDefault();
      focusCell(active + move);
    } else if (event.key === 'Home') {
      event.preventDefault();
      focusCell(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      focusCell(shown.length - 1);
    }
  }

  const heading = query.trim()
    ? t('Results for “{query}”', { query: query.trim() })
    : group === RECENT
      ? t('Recently used')
      : (EMOJI_GROUPS.find((entry) => entry.id === group)?.label ?? '');

  return (
    <div className="emoji">
      <button
        ref={toggleRef}
        type="button"
        className="btn btn--ghost btn--icon emoji__toggle"
        aria-label={t('Add emoji')}
        aria-expanded={open}
        aria-controls={panelId}
        disabled={disabled}
        onClick={() => setOpen((value) => !value)}
      >
        <span aria-hidden="true">{'\u{1F642}'}</span>
      </button>
      {open && (
        <div
          ref={panelRef}
          id={panelId}
          className="emoji__panel"
          role="dialog"
          aria-label={t('Emoji')}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              event.stopPropagation();
              close();
            }
          }}
        >
          <label className="visually-hidden" htmlFor={`${panelId}-search`}>
            {t('Search emoji')}
          </label>
          <input
            id={`${panelId}-search`}
            className="emoji__search"
            type="search"
            placeholder={t('Search emoji')}
            autoComplete="off"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            autoFocus
          />
          {!query.trim() && (
            <div className="emoji__groups" role="group" aria-label={t('Emoji categories')}>
              {recent.length > 0 && (
                <button type="button" className="emoji__group" aria-pressed={group === RECENT} aria-label={t('Recently used')} title={t('Recently used')} onClick={() => setGroup(RECENT)}>
                  <span aria-hidden="true">{'\u{1F552}'}</span>
                </button>
              )}
              {EMOJI_GROUPS.map((entry) => (
                <button
                  key={entry.id}
                  type="button"
                  className="emoji__group"
                  aria-pressed={group === entry.id}
                  aria-label={entry.label}
                  title={entry.label}
                  onClick={() => setGroup(entry.id)}
                >
                  <span aria-hidden="true">{entry.icon}</span>
                </button>
              ))}
            </div>
          )}
          <p className="emoji__heading" id={`${panelId}-heading`}>
            {heading}
          </p>
          {failed ? (
            <p className="emoji__note" role="alert">
              {t('Emoji could not be loaded.')}{' '}
              <button type="button" className="link-button" onClick={() => setEmojis(null)}>
                {t('Try again')}
              </button>
            </p>
          ) : !emojis ? (
            <p className="emoji__note" role="status">
              {t('Loading emoji…')}
            </p>
          ) : shown.length === 0 ? (
            <p className="emoji__note" role="status">
              {query.trim() ? t('No emoji found.') : t('Nothing here yet.')}
            </p>
          ) : (
            <div ref={gridRef} className="emoji__grid" role="group" aria-labelledby={`${panelId}-heading`} onKeyDown={onGridKey}>
              {shown.map((emoji, index) => (
                <button
                  key={`${emoji.emoji}-${index}`}
                  type="button"
                  className="emoji__item"
                  tabIndex={index === active ? 0 : -1}
                  aria-label={emoji.label}
                  title={emoji.label}
                  onFocus={() => setActive(index)}
                  onClick={() => pick(emoji.emoji)}
                >
                  {emoji.emoji}
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
