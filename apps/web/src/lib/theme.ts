/** Theme choice (specs/web-design REQ-2). "system" means no stored choice: CSS follows prefers-color-scheme. */
export const THEMES = ["system", "light", "dark"] as const;
export type Theme = (typeof THEMES)[number];

export const THEME_STORAGE_KEY = "gm-theme";

export const isStoredTheme = (value: unknown): value is Exclude<Theme, "system"> => value === "light" || value === "dark";

/**
 * Runs in <head> before the first paint, so a stored choice never flashes the system theme.
 * Kept tiny and dependency-free; it only sets data-theme for "light" or "dark".
 */
export const themeInitScript = `(function(){try{var t=localStorage.getItem("${THEME_STORAGE_KEY}");if(t==="light"||t==="dark")document.documentElement.setAttribute("data-theme",t)}catch(e){}})()`;
