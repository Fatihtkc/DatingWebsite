/** The shape of a Discover card while people load, so the page does not jump. Announced once by its label. */
export function DiscoverSkeleton({ label }: { label: string }) {
  return (
    <div className="discover-skeleton" role="status" aria-live="polite">
      <span className="visually-hidden">{label}&hellip;</span>
      <div className="discover-skeleton__photo skeleton" aria-hidden="true" />
      <div className="discover-skeleton__body" aria-hidden="true">
        <span className="skeleton skeleton--title" />
        <span className="skeleton skeleton--line" />
        <span className="skeleton skeleton--line skeleton--short" />
        <div className="discover-skeleton__actions">
          <span className="skeleton discover-skeleton__button" />
          <span className="skeleton discover-skeleton__button" />
        </div>
      </div>
    </div>
  );
}
