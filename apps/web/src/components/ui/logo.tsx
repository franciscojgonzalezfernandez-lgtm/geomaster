/** Provisional GEOMASTER mark: a forecast dial with its sweep. The wordmark is the product name, not a UI string. `compact`: phones see only the mark. */
export function Logo({ compact = false }: { compact?: boolean } = {}) {
  return (
    <span className="inline-flex items-center gap-2 font-display text-lg font-bold tracking-[0.08em]">
      <svg viewBox="0 0 24 24" className="size-6" fill="none" strokeWidth="2" aria-hidden="true">
        <circle cx="12" cy="12" r="10" className="stroke-you" />
        <circle cx="12" cy="12" r="5" className="stroke-you opacity-50" />
        <path d="M12 12 19 5" className="stroke-current" strokeLinecap="round" />
      </svg>
      <span className={compact ? "max-sm:sr-only" : undefined}>GEOMASTER</span>
    </span>
  );
}
