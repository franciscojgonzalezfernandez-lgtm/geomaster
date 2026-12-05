import { getFormatter, getTranslations } from "next-intl/server";

import { ui } from "@/components/ui/styles";
import type { LocalizedPost } from "@/lib/blog/posts";

/** Blog card: cluster, title, teaser and date. Plain anchor, the slug already carries the locale. */
export async function PostCard({ post, featured = false }: { post: LocalizedPost; featured?: boolean }) {
  const [t, format] = await Promise.all([getTranslations("Blog"), getFormatter()]);
  const Heading = featured ? "h2" : "h3";
  return (
    <article className={`${ui.card} group relative flex flex-col gap-3 transition-colors hover:border-you ${featured ? "p-6 sm:p-8" : ""}`}>
      <p className="font-data text-xs tracking-wide text-fg-3 uppercase">{t(`clusters.${post.cluster}.title`)}</p>
      <Heading className={featured ? "font-display text-3xl font-bold text-balance text-fg sm:text-4xl" : "text-lg font-semibold text-fg"}>
        {/* The stretched link makes the whole card clickable with one accessible name. */}
        <a href={`/${post.locale}/blog/${post.slug}`} className="after:absolute after:inset-0 focus-visible:outline-none">
          {post.title}
        </a>
      </Heading>
      <p className={`text-fg-2 ${featured ? "max-w-[60ch] text-lg" : "text-sm"}`}>{post.description}</p>
      <p className="mt-auto font-data text-xs text-fg-3">
        <time dateTime={post.published}>{format.dateTime(new Date(post.published), { dateStyle: "long", timeZone: "UTC" })}</time>
      </p>
    </article>
  );
}
