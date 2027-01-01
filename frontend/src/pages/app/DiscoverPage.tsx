import { useEffect, useMemo, useRef, useState, type CSSProperties } from 'react';
import { keepPreviousData, useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { getUserImages } from '@/api/userApi';
import { Button } from '@/components/common/Button';
import { EmptyState, ErrorState } from '@/components/common/StateViews';
import { Icon } from '@/components/common/Icon';
import { SelectField } from '@/components/common/SelectField';
import { FormField } from '@/components/common/FormField';
import { DiscoverCard } from '@/components/dating/DiscoverCard';
import { DiscoverSkeleton } from '@/components/dating/DiscoverSkeleton';
import { MatchNotice, type LikeNotice } from '@/components/dating/MatchNotice';
import { getNearbyUsers, MAX_DISTANCE_KM, MIN_DISTANCE_KM } from '@/features/discover/discoverApi';
import { loadDistance, loadSeen, saveDistance, saveSeen } from '@/features/discover/discoverStorage';
import { ageProblem, buildQueue, filterParams, hasActiveFilters, NO_FILTERS, searchKey, type DiscoverFilters, type DiscoverSearch } from '@/features/discover/filters';
import { useDebouncedValue } from '@/hooks/useDebouncedValue';
import type { LikeOutcome } from '@/features/likes/likeFlow';
import { useLikeUser } from '@/features/likes/useLikeUser';
import { approvedImages } from '@/features/media/images';
import { GENDER_OPTIONS, RELATIONSHIP_OPTIONS } from '@/features/profile/options';
import { LocationUpdateControl } from '@/features/location/LocationUpdateControl';
import { usePageTitle } from '@/hooks/usePageTitle';
import type { NearbyUser } from '@/types/social';
import { cx } from '@/utils/cx';
import { displayName, nextPageParam } from '@/utils/format';

const PREFETCH_WHEN_BELOW = 3;
/**
 * How long the distance and the filters must stay unchanged before they are searched. The nearby endpoint allows
 * 30 requests per minute per member; a slider fires a change on every 1 km step, so searching on each one used to
 * reach that limit (429) after a few drags. Releasing the slider searches at once.
 */
export const SEARCH_DELAY_MS = 400;

function toNotice(outcome: LikeOutcome, user: NearbyUser): LikeNotice {
  const name = displayName(user);
  if (outcome.kind === 'matched') return { kind: 'matched', userId: user.id, name };
  if (outcome.kind === 'already-liked') return { kind: 'already-liked', name };
  return { kind: 'liked', name, matchCheckFailed: outcome.matchCheckFailed };
}

export function DiscoverPage() {
  usePageTitle('Discover');

  const [distanceKm, setDistanceKm] = useState(loadDistance); // shown at once while the slider moves
  const [filters, setFilters] = useState<DiscoverFilters>(NO_FILTERS);
  const [seen, setSeen] = useState(loadSeen);
  const [notice, setNotice] = useState<LikeNotice | null>(null);
  const [controlsOpen, setControlsOpen] = useState(false); // phones and tablets only (CSS)
  const like = useLikeUser();

  // The server searches from the stored location, so results load without asking the browser. The
  // location control below refreshes the stored location (automatically once per session when the
  // browser already allows it) and invalidates ['nearby'] when it does.
  // F10: the server filters. The distance and the filters are searched together once they have been still for
  // SEARCH_DELAY_MS, keyed by what would be sent (searchKey), so the same values never search twice.
  const draft = useMemo<DiscoverSearch>(() => ({ distanceKm, filters }), [distanceKm, filters]);
  const [search, searchNow] = useDebouncedValue(draft, SEARCH_DELAY_MS, searchKey);
  const searchedKm = search.distanceKm;
  const params = useMemo(() => filterParams(search.filters), [search.filters]);
  const agesWrong = ageProblem(filters);
  useEffect(() => saveDistance(searchedKm), [searchedKm]);

  // One query per search: a newer search never shows an older answer (each result is stored under its own key,
  // and a superseded request is cancelled through its signal). The previous people stay visible while it loads.
  const nearby = useInfiniteQuery({
    queryKey: ['nearby', searchedKm, params],
    queryFn: ({ pageParam, signal }) => getNearbyUsers({ distanceKm: searchedKm, page: pageParam, filters: params }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
    placeholderData: keepPreviousData,
  });
  const updating = nearby.isPlaceholderData;

  const loaded = useMemo(() => nearby.data?.pages.flatMap((page) => page.content) ?? [], [nearby.data]);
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

  function markSeen(id: number) {
    setSeen((previous) => {
      const next = new Set(previous);
      next.add(id);
      saveSeen(next);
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
      onError: (error) => setNotice({ kind: 'error', text: toUserMessage(error, "We couldn't send your like. Please try again.") }),
    });
  }

  function onPass(user: NearbyUser) {
    setNotice(null);
    markSeen(user.id);
  }

  const fill = `${((distanceKm - MIN_DISTANCE_KM) / (MAX_DISTANCE_KM - MIN_DISTANCE_KM)) * 100}%`;
  const wider = Math.min(MAX_DISTANCE_KM, searchedKm + 25);

  return (
    <div className="container page discover-page">
      <header className="page__header discover-page__header">
        <div>
          <h1 className="page__title">Discover</h1>
          <p className="discover-page__lead">People within {searchedKm} km of your saved location.</p>
        </div>
      </header>

      <div className="discover-layout">
      <aside className={cx('discover-controls', controlsOpen && 'is-open')} aria-label="Search settings">
        {/* Wide screens: a plain heading and the settings always shown. Phones and tablets: a disclosure with a
            summary, so the person comes first. Which one shows is decided by CSS (60rem). */}
        <h2 className="discover-controls__title discover-controls__title--static">
          <Icon name="filters" />
          Search settings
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
            Search settings
            <span className="discover-controls__summary">
              {distanceKm} km{hasActiveFilters(filters) ? ' \u00b7 filters on' : ''}
            </span>
          </button>
        </h2>
        <div id="discover-settings" className="discover-controls__body">
        <div className="discover-controls__distance range-field">
          <div className="range-field__head">
            <label htmlFor="discover-distance" className="field__label">
              Distance
            </label>
            <output htmlFor="discover-distance" className="range-field__value">
              up to {distanceKm} km
            </output>
          </div>
          <input
            id="discover-distance"
            className="range"
            type="range"
            style={{ '--fill': fill } as CSSProperties}
            aria-valuetext={`up to ${distanceKm} km`}
            min={MIN_DISTANCE_KM}
            max={MAX_DISTANCE_KM}
            step={1}
            value={distanceKm}
            onChange={(event) => setDistanceKm(Number(event.target.value))}
            onPointerUp={searchNow}
          />
          <div className="range-field__scale" aria-hidden="true">
            <span>{MIN_DISTANCE_KM} km</span>
            <span>{MAX_DISTANCE_KM} km</span>
          </div>
        </div>
        <details className="control-section">
          <summary>
            Filters
            {hasActiveFilters(filters) && <span className="control-section__state"> · on</span>}
          </summary>
          <div className="control-section__body">
          <p className="field__hint">Only people who match are shown. People you already liked don&rsquo;t come back.</p>
          <div className="form-grid">
            <FormField label="Youngest" type="number" inputMode="numeric" min={18} max={120} value={filters.minAge} onChange={(e) => setFilters({ ...filters, minAge: e.target.value })} />
            <FormField label="Oldest" type="number" inputMode="numeric" min={18} max={120} value={filters.maxAge} onChange={(e) => setFilters({ ...filters, maxAge: e.target.value })} />
            <SelectField label="Gender" placeholder="Anyone" options={GENDER_OPTIONS} value={filters.gender} onChange={(e) => setFilters({ ...filters, gender: e.target.value })} />
            <SelectField label="Looking for" placeholder="Anything" options={RELATIONSHIP_OPTIONS} value={filters.relationshipType} onChange={(e) => setFilters({ ...filters, relationshipType: e.target.value })} />
          </div>
          {agesWrong && (
            <p className="field__error" role="alert">
              {agesWrong}
            </p>
          )}
          {hasActiveFilters(filters) && (
            <Button variant="ghost" onClick={() => setFilters(NO_FILTERS)}>
              Clear filters
            </Button>
          )}
          </div>
        </details>
        <LocationUpdateControl auto variant="collapsible" />
        </div>
      </aside>

      <section className="discover-stage" aria-label="People near you" aria-busy={updating || nearby.isPending}>
      <MatchNotice notice={notice} />
      {updating && (
        <p className="status-pill" role="status">
          <span className="btn__spinner" aria-hidden="true" />
          Updating results
        </p>
      )}

      {nearby.isPending ? (
        <DiscoverSkeleton label="Finding people near you" />
      ) : nearby.isError && !current ? (
        <ErrorState error={nearby.error} onRetry={() => void nearby.refetch()} fallback="We couldn't load people nearby." />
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
        <DiscoverSkeleton label="Looking for more people" />
      ) : (
        <EmptyState
          title="No one new nearby"
          action={
            hasActiveFilters(filters) ? (
              <Button variant="secondary" onClick={() => setFilters(NO_FILTERS)}>
                Clear filters
              </Button>
            ) : searchedKm < MAX_DISTANCE_KM ? (
              <Button variant="secondary" onClick={() => setDistanceKm(wider)}>
                Search up to {wider} km
              </Button>
            ) : undefined
          }
        >
          {hasActiveFilters(filters)
            ? 'No one matches your filters. Try widening them, or increase the distance.'
            : 'You have seen everyone within this distance. Try increasing it, or check back later.'}
        </EmptyState>
      )}
      </section>
      </div>
    </div>
  );
}
