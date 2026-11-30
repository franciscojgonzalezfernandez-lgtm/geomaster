export type RailItem = { href: string; label: string; current?: boolean };

/**
 * Project navigation (specs/web-design REQ-13): a side rail from 860 px, a scrolling tab bar below.
 * Items point at views that exist; the dashboard spec adds Competitors, Cited pages and Recommendations.
 */
export function ProjectRail({ label, title, meta, items }: { label: string; title: string; meta: string; items: RailItem[] }) {
  return (
    <nav
      aria-label={label}
      className="sticky top-14 z-10 -mx-4 flex gap-1 overflow-x-auto border-b border-line bg-rail px-2 py-1 sm:-mx-6 min-[860px]:top-20 min-[860px]:mx-0 min-[860px]:flex-col min-[860px]:self-start min-[860px]:overflow-visible min-[860px]:rounded-md min-[860px]:border min-[860px]:p-3"
    >
      <div className="hidden border-b border-line px-3 pt-1 pb-4 min-[860px]:mb-2 min-[860px]:block">
        <p className="font-display text-lg leading-tight font-bold tracking-wide break-all text-fg">{title}</p>
        <p className="mt-1 text-xs text-fg-3">{meta}</p>
      </div>
      {items.map((item) => (
        <a
          key={item.href}
          href={item.href}
          aria-current={item.current ? "page" : undefined}
          className="rounded-sm px-3 py-2 text-sm font-medium whitespace-nowrap text-fg-2 transition-colors duration-150 hover:bg-panel-2 hover:text-fg aria-[current=page]:bg-panel-2 aria-[current=page]:text-fg aria-[current=page]:shadow-[inset_0_-2px_0_var(--gm-you)] min-[860px]:aria-[current=page]:shadow-[inset_2px_0_0_var(--gm-you)]"
        >
          {item.label}
        </a>
      ))}
    </nav>
  );
}
