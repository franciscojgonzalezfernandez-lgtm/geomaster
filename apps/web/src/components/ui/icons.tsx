import type { ReactNode } from "react";

/**
 * Line icons (specs/web-design T14): 24px grid, 1.6px stroke, `currentColor`. Always decorative and
 * next to a word, so they are hidden from assistive technology.
 */
const PATHS = {
  domains: (
    <>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M3.5 12h17M12 3.5c2.6 2.5 3.8 5.3 3.8 8.5s-1.2 6-3.8 8.5c-2.6-2.5-3.8-5.3-3.8-8.5S9.4 6 12 3.5Z" />
    </>
  ),
  prompts: (
    <>
      <path d="M4 5.5h16v11h-8.5L7 20.5v-4H4Z" />
      <path d="M10 9.3c.3-1 1.1-1.5 2-1.5 1.1 0 2 .7 2 1.7 0 1.3-2 1.5-2 2.6M12 14v.1" />
    </>
  ),
  engines: (
    <>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M12 12V3.5M12 12l7.4 4.2M12 12l-7.4 4.2" />
      <circle cx="12" cy="12" r="2" fill="currentColor" />
    </>
  ),
  languages: (
    <>
      <path d="M3.5 6.5h9M8 4.2v2.3M11 6.5c-.8 3.2-3.2 5.8-6.8 7.3M5.5 8.8c1.3 2.2 3.2 3.9 5.5 5" />
      <path d="m11.5 20 4.3-10 4.2 10M13 16.8h5.6" />
    </>
  ),
  scans: (
    <>
      <path d="M4 12a8 8 0 0 1 14-5.3L20 9M20 4.5V9h-4.5" />
      <path d="M20 12a8 8 0 0 1-14 5.3L4 15M4 19.5V15h4.5" />
    </>
  ),
  competitors: <path d="M3.5 20.5h17M5.5 17.5v-5h3v5ZM10.5 17.5V5h3v12.5ZM15.5 17.5V9h3v8.5Z" />,
  history: (
    <>
      <path d="M4 4v16h16" />
      <path d="m7 15 3.5-4 3 2.5L19.5 7" />
      <circle cx="19.5" cy="7" r="1.2" fill="currentColor" />
    </>
  ),
  recommendations: <path d="M4 6.5 5.5 8 8 5M4 12.5 5.5 14 8 11M4 18.5 5.5 20 8 17M11.5 6.5H20M11.5 12.5H20M11.5 18.5H20" />,
  verification: (
    <>
      <path d="M12 3.5 19 6v5.5c0 4.3-2.8 7.5-7 9-4.2-1.5-7-4.7-7-9V6Z" />
      <path d="m8.8 12 2.2 2.3 4.3-4.6" />
    </>
  ),
  artifacts: (
    <>
      <path d="M6 3.5h8l4.5 4.5v12.5H6Z" />
      <path d="M14 3.5V8h4.5M9 12h6.5M9 15.5h4.5" />
    </>
  ),
  seats: (
    <>
      <circle cx="9" cy="8.5" r="3.3" />
      <path d="M3 19.5c.4-3.6 2.8-5.5 6-5.5s5.6 1.9 6 5.5M15.5 5.5a3.2 3.2 0 0 1 0 6M17.5 14.5c2 .7 3.2 2.4 3.5 5" />
    </>
  ),
  consulting: (
    <>
      <rect x="3.5" y="6" width="11.5" height="12" rx="1.5" />
      <path d="m15 11 5.5-3.2v8.4L15 13" />
    </>
  ),
  card: (
    <>
      <rect x="3" y="5.5" width="18" height="13" rx="1.8" />
      <path d="M3 10h18M6.5 15h4" />
    </>
  ),
  invoice: (
    <>
      <path d="M5.5 3.5h13v17l-2.2-1.5-2.2 1.5-2.1-1.5L9.8 20.5 7.7 19l-2.2 1.5Z" />
      <path d="M9 8.5h6M9 12.5h6" />
    </>
  ),
  calendar: (
    <>
      <rect x="4" y="5.5" width="16" height="15" rx="1.5" />
      <path d="M4 10h16M8.5 3.5v4M15.5 3.5v4" />
    </>
  ),
  user: (
    <>
      <circle cx="12" cy="8" r="3.8" />
      <path d="M4.5 20.5c.6-4.3 3.5-6.5 7.5-6.5s6.9 2.2 7.5 6.5" />
    </>
  ),
  download: <path d="M12 4v11M7.5 11 12 15.5 16.5 11M4.5 19.5h15" />,
  trash: <path d="M4.5 7h15M9.5 7V4.5h5V7M6.5 7l1 13.5h9l1-13.5M10.2 10.5v6.5M13.8 10.5v6.5" />,
  answers: <path d="M3.5 4.5h12v8.5H9L6 16v-3H3.5ZM18 8h2.5v8.5H18v3l-3-3h-3.5" />,
  check: <path d="m5 12.5 4.5 4.5L19 7.5" />,
  plus: <path d="M12 5v14M5 12h14" />,
  minus: <path d="M5 12h14" />,
  arrow: <path d="M4.5 12h15M14 6.5l5.5 5.5-5.5 5.5" />,
} satisfies Record<string, ReactNode>;

export type IconName = keyof typeof PATHS;

export function Icon({ name, className = "size-5" }: { name: IconName; className?: string }) {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.6"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`shrink-0 ${className}`}
    >
      {PATHS[name]}
    </svg>
  );
}

/** One colour per kind of feature, so a list of them can be scanned: measuring, knowing, acting, people. */
export const ICON_GROUP: Partial<Record<IconName, string>> = {
  domains: "bg-you/10 text-you",
  prompts: "bg-you/10 text-you",
  engines: "bg-you/10 text-you",
  languages: "bg-you/10 text-you",
  scans: "bg-you/10 text-you",
  competitors: "bg-rival-1/10 text-rival-1",
  history: "bg-rival-1/10 text-rival-1",
  answers: "bg-rival-1/10 text-rival-1",
  recommendations: "bg-good/10 text-good",
  verification: "bg-good/10 text-good",
  artifacts: "bg-good/10 text-good",
  seats: "bg-rival-2/10 text-rival-2",
  consulting: "bg-rival-2/10 text-rival-2",
};

/** An icon on a tinted square, the lead of a card or row. */
export function IconTile({ name, tone, className = "size-10" }: { name: IconName; tone?: string; className?: string }) {
  return (
    <span className={`grid shrink-0 place-items-center rounded-sm ${tone ?? ICON_GROUP[name] ?? "bg-line text-fg-2"} ${className}`}>
      <Icon name={name} />
    </span>
  );
}
