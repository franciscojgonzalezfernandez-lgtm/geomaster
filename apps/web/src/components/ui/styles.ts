/** Shared class lists for the "Prognose" design system (specs/web-design). Tokens only, no raw colours. */
export const ui = {
  h1: "font-display text-3xl font-bold tracking-wide text-fg",
  h2: "font-display text-xl font-bold tracking-wide text-fg",
  muted: "text-sm text-fg-3",
  card: "rounded-md border border-line bg-panel p-4",
  chip: "rounded-sm border border-line-2 px-2 py-0.5 font-data text-xs text-fg-2",
  input:
    "rounded-sm border border-line-2 bg-panel px-3 py-2 text-fg placeholder:text-fg-3 focus-visible:border-you focus-visible:outline-none",
  buttonPrimary:
    "inline-flex items-center justify-center gap-2 rounded-sm bg-you px-4 py-2 text-sm font-semibold text-you-ink transition-[filter] duration-150 hover:brightness-110 disabled:cursor-not-allowed disabled:opacity-60",
  buttonSecondary:
    "inline-flex items-center justify-center gap-2 rounded-sm border border-line-2 px-4 py-2 text-sm font-semibold text-fg transition-colors duration-150 hover:bg-panel-2 disabled:cursor-not-allowed disabled:opacity-60",
  link: "underline-offset-4 hover:underline",
  error: "text-sm text-bad",
  /** Chart-paper hairline grid for public page grounds. */
  paper:
    "bg-[linear-gradient(var(--gm-grid)_1px,transparent_1px),linear-gradient(90deg,var(--gm-grid)_1px,transparent_1px)] bg-size-[48px_48px]",
} as const;
