/**
 * Looping ticker of the engines, languages and markets GEOMASTER measures (REQ-15, REQ-16). The first
 * list is the content; the second is a copy for a seamless loop, hidden from assistive technology. A
 * checkbox pauses it (WCAG 2.2.2); hover and keyboard focus pause it too; reduced motion shows one row.
 */
export function Ticker({ label, pause, items }: { label: string; pause: string; items: string[] }) {
  const list = (hidden: boolean) => (
    <ul aria-label={hidden ? undefined : label} aria-hidden={hidden || undefined} className="ticker-row flex flex-none gap-3 pr-3">
      {items.map((item) => (
        <li key={item} className="rounded-full border border-line-2 bg-panel px-3 py-1.5 font-data text-sm whitespace-nowrap text-fg-2">
          {item}
        </li>
      ))}
    </ul>
  );
  return (
    <section aria-label={label} className="ticker border-y border-line py-5">
      <div className="ticker-track flex overflow-hidden">
        {list(false)}
        {list(true)}
      </div>
      <label className="mx-auto mt-3 flex max-w-6xl items-center justify-end gap-2 px-4 text-sm text-fg-3 sm:px-6">
        <input type="checkbox" className="ticker-pause size-4 accent-(--gm-you)" />
        {pause}
      </label>
    </section>
  );
}
