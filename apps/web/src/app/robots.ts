import type { MetadataRoute } from "next";

import { siteUrl } from "@/lib/site";

/** Search and AI assistants, named so their access is explicit (specs/blog REQ-7). */
const AI_CRAWLERS = [
  "GPTBot",
  "OAI-SearchBot",
  "ChatGPT-User",
  "ClaudeBot",
  "Claude-SearchBot",
  "Claude-User",
  "Google-Extended",
  "PerplexityBot",
  "Applebot-Extended",
];

/** App and API routes are private; everything else is public. A named group must repeat the disallows. */
const DISALLOW = ["/api/", "/*/projects", "/*/design"];

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      { userAgent: "*", allow: "/", disallow: DISALLOW },
      { userAgent: AI_CRAWLERS, allow: "/", disallow: DISALLOW },
    ],
    sitemap: `${siteUrl()}/sitemap.xml`,
  };
}
