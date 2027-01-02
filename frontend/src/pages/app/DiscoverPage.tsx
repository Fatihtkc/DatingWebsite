import { useEffect, useMemo, useRef, useState, type CSSProperties } from 'react';
import { keepPreviousData, useInfiniteQuery, useMutation, useQuery } from '@tanstack/react-query';
import { ApiError, toUserMessage } from '@/api/errors';
import { getUserImages } from '@/api/userApi';
import { Button } from '@/components/common/Button';
import { EmptyState, ErrorState } from '@/components/common/StateViews';
import { Icon } from '@/components/common/Icon';
import { SelectField } from '@/components/common/SelectField';
import { FormField } from '@/components/common/FormField';
import { DiscoverCard } from '@/components/dating/DiscoverCard';
import { DiscoverSkeleton } from '@/components/dating/DiscoverSkeleton';
import { MatchNotice, type LikeNotice } from '@/components/dating/MatchNotice';
import { BATCH_SIZE, getRecommendations, MAX_DISTANCE_KM, MIN_DISTANCE_KM, passUser, undoPass } from '@/features/discover/discoverApi';
import { loadSearch, saveSearch } from '@/features/discover/discoverStorage';
import { ageProblem, buildQueue, filterParams, hasActiveFilters, NO_FILTERS, searchKey, type DiscoverFilters, type DiscoverSearch } from '@/features/discover/filters';
import { useDebouncedValue } from '@/hooks/useDebouncedValue';
import { useAuth } from '@/features/auth/useAuth';
import type { LikeOutcome } from '@/features/likes/likeFlow';
import { useLikeUser } from '@/features/likes/useLikeUser';
import { approvedImages } from '@/features/media/images';
import { GENDER_OPTIONS, RELATIONSHIP_OPTIONS } from '@/features/profile/options';
import { LocationUpdateControl } from '@/features/location/LocationUpdateControl';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import type { NearbyUser } from '@/types/social';
import { cx } from '@/utils/cx';
import { displayName } from '@/utils/format';

const PREFETCH_WHEN_BELOW = 3;
/**
 * How long the distance and the filters must stay unchanged before they are searched. The endpoint allows
 * 30 requests per minute per member; a slider fires a change on every 1 km step, so searching on each one used to
 * reach that limit (429) after a few drags. Releasing the slider searches at once.
 */
export const SEARCH_DELAY_MS = 400;

/** False when the last answer held only people from earlier ones: asking again would not help. */
function bringsSomeoneNew(answers: readonly NearbyUser[][]): boolean {
  const earlier = new Set(answers.slice(0, -1).flat().map((user) => user.id));
  return answers.at(-1)?.some((user) => !earlier.has(user.id)) ?? false;
}

function toNotice(outcome: LikeOutcome, user: NearbyUser): LikeNotice {
  const name = displayName(user);
  if (outcome.kind === 'matched') return { kind: 'matched', userId: user.id, name };
  if (outcome.kind === 'already-liked') return { kind: 'already-liked', name };
  return { kind: 'liked', name, matchCheckFailed: outcome.matchCheckFailed };
}

export function DiscoverPage() {
  usePageTitle(t('Discover'));

  const { state } = useAuth();
  const userId = state.status === 'authenticated' ? state.session.userId : 0;
  const [stored] = useState(() => loadSearch(userId));
  const [distanceKm, setDistanceKm] = useState(stored.distanceKm); // shown at once while the slider moves
  const [filters, setFilters] = useState<DiscoverFilters>(stored.filters);
  const [seen, setSeen] = useState<ReadonlySet<number>>(new Set()); // liked or passed on this visit
  const [notice, setNotice] = useState<LikeNotice | null>(null);
  const [controlsOpen, setControlsOpen] = useState(false); // phones and tablets only (CSS)
  const like = useLikeUser();
  // One after the other, so "Undo" never overtakes the pass it takes back.
  const pass = useMutation({
    scope: { id: 'discover-pass' },
    mutationFn: ({ userId: id, undo }: { userId: number; undo: boolean }) => (undo ? undoPass(id) : passUser(id)),
    onError: (error, { undo }) => {
      // A person who is gone (404) needs no pass.
      if (error instanceof ApiError && error.status === 404) return;
      setNotice({ kind: 'error', text: toUserMessage(error, undo ? t("We couldn't undo that. Please try again.") : t("We couldn't save your pass, so this person may come back.")) });
    },
  });

  // The server searches from the stored location, so results load without asking the browser. The
  // location control below refreshes the stored location (automatically once per session when the
  // browser already allows it) and invalidates ['discover'] when it does.
  // The server filters. The distance and the filters are searched together once they have been still for
  // SEARCH_DELAY_MS, keyed by what would be sent (searchKey), so the same values never search twice.
  const draft = useMemo<DiscoverSearch>(() => ({ distanceKm, filters }), [distanceKm, filters]);
  const [search, searchNow] = useDebouncedValue(draft, SEARCH_DELAY_MS, searchKey);
  const searchedKm = search.distanceKm;
  const params = useMemo(() => filterParams(search.filters), [search.filters]);
  const agesWrong = ageProblem(filters);
  useEffect(() => saveSearch(userId, search), [userId, search]);

  // One query per search: a newer search never shows an older answer (each result is stored under its own key,
  // and a superseded request is cancelled through its signal). The previous people stay visible while it loads.
  // A "page" is simply the next answer: whoever was liked or passed on is left out of it, and whoever is still waiting
  // is in it again (buildQueue drops the repeats). Nothing is kept after leaving the page, so it never shows old people.
  const nearby = useInfiniteQuery({
    queryKey: ['discover', searchedKm, params],
    queryFn: ({ signal }) => getRecommendations({ distanceKm: searchedKm, filters: params }, signal),
    initialPageParam: 0,
    getNextPageParam: (last, all) => (last.length === BATCH_SIZE && bringsSomeoneNew(all) ? all.length : undefined),
    gcTime: 0,
    placeholderData: keepPreviousData,
  });
  const updating = nearby.isPlaceholderData;

  const loaded = useMemo(() => nearby.data?.pages.flat() ?? [], [nearby.data]);
  const queue = useMemo(() => buildQueue(loaded, seen), [loaded, seen]);
  const current = queue[0];

  // Keep a few profiles ready, and keep going when everyone loaded so far was already seen this session.
  // Never while a request runs (a next-page request would cancel and restart it) or while an older search is shown.
  const { hasNextPage, isFetching, isError, fetchNextPage } = nearby;
  useEffect(() => {
    if (queue.length < PREFETCH_WHEN_BELOW && hasNextPage && !isFetching && !isError && !updating) void fetchNextPage();
  }, [queue.length, hasNextPage, isFetching, isError, updating, fetchNextPage]);

  // Some mappers return photos with the nearby result, others do not; fetch them only when missing.
  const embedded = approvedImages(current?.images);
  const fetched = useQuery({
    queryKey: ['user-images', current?.id],
    queryFn: ({ signal }) => getUserImages(current?.id ?? 0, signal),
    enabled: current !== undefined && embedded.length === 0,
  });
  const images = embedded.length > 0 ? embedded : approvedImages(fetched.data);

  // Move focus to the new person's name so screen-reader users hear who is next.
  const firstRender = useRef(true);
  useEffect(() => {
    if (firstRender.current) {
      firstRender.current = false;
      return;
    }
    if (current) document.getElementById(`discover-${current.id}`)?.focus();
  }, [current?.id]); // eslint-disable-line react-hooks/exhaustive-deps -- only the identity of the card matters

  function markSeen(id: number, isSeen = true) {
    setSeen((previous) => {
      const next = new Set(previous);
      if (isSeen) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  function onLike(user: NearbyUser) {
    setNotice(null);
    like.mutate(user.id, {
      onSuccess: (outcome) => {
        markSeen(user.id);
        setNotice(toNotice(outcome, user));
      },
      onError: (error) => setNotice({ kind: 'error', text: toUserMessage(error, t("We couldn't send your like. Please try again.")) }),
    });
  }

  function onPass(user: NearbyUser) {
    // The next person shows at once; the pass is sent in the background.
    markSeen(user.id);
    setNotice({ kind: 'passed', userId: user.id, name: displayName(user) });
    pass.mutate({ userId: user.id, undo: false });
  }

  function onUndoPass(id: number) {
    markSeen(id, false);
    setNotice(null);
    pass.mutate({ userId: id, undo: true });
  }

  const fill = `${((distanceKm - MIN_DISTANCE_KM) / (MAX_DISTANCE_KM - MIN_DISTANCE_KM)) * 100}%`;
  const wider = Math.min(MAX_DISTANCE_KM, searchedKm + 25);

  return (
    <div className="container page discover-page">
      <header className="page__header discover-page__header">
        <div>
          <h1 className="page__title">{t('Discover')}</h1>
          <p className="discover-page__lead">{t('People within {searchedKm} km of your saved location.', { searchedKm })}</p>
        </div>
      </header>

      <div className="discover-layout">
      <aside className={cx('discover-controls', controlsOpen && 'is-open')} aria-label={t('Search settings')}>
        {/* Wide screens: a plain heading and the settings always shown. Phones and tablets: a disclosure with a
            summary, so the person comes first. Which one shows is decided by CSS (60rem). */}
        <h2 className="discover-controls__title discover-controls__title--static">
          <Icon name="filters" />
          {t('Search settings')}
        </h2>
        <h2 className="discover-controls__title discover-controls__title--toggle">
          <button
            type="button"
            className="discover-controls__toggle"
            aria-expanded={controlsOpen}
            aria-controls="discover-settings"
            onClick={() => setControlsOpen((open) => !open)}
          >
            <Icon name="filters" />
            {t('Search settings')}
            <span className="discover-controls__summary">
              {distanceKm}{' '}{t('km')}{hasActiveFilters(filters) && ` \u00b7 ${t('filters on')}`}
            </span>
          </button>
        </h2>
        <div id="discover-settings" className="discover-controls__body">
        <div className="discover-controls__distance range-field">
          <div className="range-field__head">
            <label htmlFor="discover-distance" className="field__label">
              {t('Distance')}
            </label>
            <output htmlFor="discover-distance" className="range-field__value">
              {t('up to {distanceKm} km', { distanceKm })}
            </output>
          </div>
          <input
            id="discover-distance"
            className="range"
            type="range"
            style={{ '--fill': fill } as CSSProperties}
            aria-valuetext={t('up to {distanceKm} km', { distanceKm })}
            min={MIN_DISTANCE_KM}
            max={MAX_DISTANCE_KM}
            step={1}
            value={distanceKm}
            onChange={(event) => setDistanceKm(Number(event.target.value))}
            onPointerUp={searchNow}
          />
          <div className="range-field__scale" aria-hidden="true">
            <span>{t('{minDistanceKm} km', { minDistanceKm: MIN_DISTANCE_KM })}</span>
            <span>{t('{maxDistanceKm} km', { maxDistanceKm: MAX_DISTANCE_KM })}</span>
          </div>
        </div>
        <details className="control-section">
          <summary>
            {t('Filters')}
            {hasActiveFilters(filters) && <span className="control-section__state"> · {t('on')}</span>}
          </summary>
          <div className="control-section__body">
          <p className="field__hint">{t('Only people who match are shown. People you liked don’t come back; people you passed on can after 30 days.')}</p>
          <div className="form-grid">
            <FormField label={t('Youngest')} type="number" inputMode="numeric" min={18} max={120} value={filters.minAge} onChange={(e) => setFilters({ ...filters, minAge: e.target.value })} />
            <FormField label={t('Oldest')} type="number" inputMode="numeric" min={18} max={120} value={filters.maxAge} onChange={(e) => setFilters({ ...filters, maxAge: e.target.value })} />
            <SelectField label={t('Gender')} placeholder={t('Anyone')} options={GENDER_OPTIONS} value={filters.gender} onChange={(e) => setFilters({ ...filters, gender: e.target.value })} />
            <SelectField label={t('Looking for')} placeholder={t('Anything')} options={RELATIONSHIP_OPTIONS} value={filters.relationshipType} onChange={(e) => setFilters({ ...filters, relationshipType: e.target.value })} />
          </div>
          {agesWrong && (
            <p className="field__error" role="alert">
              {agesWrong}
            </p>
          )}
          {hasActiveFilters(filters) && (
            <Button variant="ghost" onClick={() => setFilters(NO_FILTERS)}>
              {t('Clear filters')}
            </Button>
          )}
          </div>
        </details>
        <LocationUpdateControl auto variant="collapsible" />
        </div>
      </aside>

      <section className="discover-stage" aria-label={t('People near you')} aria-busy={updating || nearby.isPending}>
      <MatchNotice notice={notice} onUndoPass={onUndoPass} />
      {updating && (
        <p className="status-pill" role="status">
          <span className="btn__spinner" aria-hidden="true" />
          {t('Updating results')}
        </p>
      )}

      {nearby.isPending ? (
        <DiscoverSkeleton label={t('Finding people near you')} />
      ) : nearby.isError && !current ? (
        <ErrorState error={nearby.error} onRetry={() => void nearby.refetch()} fallback={t("We couldn't load people nearby.")} />
      ) : current ? (
        <DiscoverCard
          key={current.id}
          user={current}
          images={images}
          busy={like.isPending || updating}
          onLike={() => onLike(current)}
          onPass={() => onPass(current)}
        />
      ) : nearby.isFetchingNextPage || nearby.hasNextPage ? (
        <DiscoverSkeleton label={t('Looking for more people')} />
      ) : (
        <EmptyState
          title={t('No one new nearby')}
          action={
            hasActiveFilters(filters) ? (
              <Button variant="secondary" onClick={() => setFilters(NO_FILTERS)}>
                {t('Clear filters')}
              </Button>
            ) : searchedKm < MAX_DISTANCE_KM ? (
              <Button variant="secondary" onClick={() => setDistanceKm(wider)}>
                {t('Search up to {wider} km', { wider })}
              </Button>
            ) : undefined
          }
        >
          {hasActiveFilters(filters)
            ? t('No one matches your filters. Try widening them, or increase the distance.')
            : t('You have seen everyone within this distance. Try increasing it, or check back later.')}
        </EmptyState>
      )}
      </section>
      </div>
    </div>
  );
}
