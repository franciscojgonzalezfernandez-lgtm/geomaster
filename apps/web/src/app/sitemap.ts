import type { MetadataRoute } from "next";

import { sitemapEntries } from "@/lib/blog/feeds";
import { siteUrl } from "@/lib/site";

/** sitemap.xml: home, blog index and posts in every locale, with hreflang alternates (specs/blog REQ-7). */
export default function sitemap(): MetadataRoute.Sitemap {
  return sitemapEntries(siteUrl());
}
