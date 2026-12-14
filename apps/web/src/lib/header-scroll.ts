/** Scroll distance from the top within which the public header always shows (its own height). */
export const HEADER_HEIGHT = 64;
/** Smaller moves are ignored, so a resting finger does not make the header flicker. */
export const SCROLL_SLACK = 8;

export interface HeaderScroll {
  y: number;
  hidden: boolean;
}

/** Next header state for a scroll position: hidden going down, back going up or near the top (REQ-19). */
export function nextHeaderScroll(prev: HeaderScroll, scrollY: number, maxY: number): HeaderScroll {
  // iOS overscroll reports positions outside the page; clamping keeps the bounce from toggling the header.
  const y = Math.min(Math.max(scrollY, 0), Math.max(maxY, 0));
  if (y <= HEADER_HEIGHT) return { y, hidden: false };
  if (Math.abs(y - prev.y) < SCROLL_SLACK) return prev;
  return { y, hidden: y > prev.y };
}
