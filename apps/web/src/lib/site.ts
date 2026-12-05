/** Public origin for canonical, hreflang, sitemap and JSON-LD URLs (NFR-09). */
export function siteUrl(): string {
  return (process.env.SITE_URL ?? process.env.BETTER_AUTH_URL ?? "http://localhost:3000").replace(/\/$/, "");
}
