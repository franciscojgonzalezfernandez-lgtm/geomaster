import { routing, type AppLocale } from "@/i18n/routing";

/** Blog clusters (FR-BLOG-01), in index order. */
export const CLUSTERS = ["fundamentals", "measurement", "playbooks", "sectors", "dach", "comparisons"] as const;
export type Cluster = (typeof CLUSTERS)[number];

/** One translation of a post. Its body lives in `content/blog/<locale>/<slug>.mdx`. */
export interface PostTranslation {
  slug: string;
  title: string;
  /** Meta description and card teaser, ≤ 160 characters. */
  description: string;
  /** "Quick answer" shown on top of the post: the passage assistants quote (REQ-5). */
  answer: string;
}

export interface Post {
  /** Stable id shared by all translations (hreflang groups). */
  id: string;
  cluster: Cluster;
  /** ISO dates (YYYY-MM-DD). */
  published: string;
  updated?: string;
  translations: Partial<Record<AppLocale, PostTranslation>>;
}

/** A post in one locale. */
export type LocalizedPost = Omit<Post, "translations"> & PostTranslation & { locale: AppLocale };

/** The single list of posts (specs/blog design). Newest first is not required; helpers sort. */
export const POSTS: Post[] = [
  {
    id: "what-is-geo",
    cluster: "fundamentals",
    published: "2026-12-05",
    translations: {
      en: {
        slug: "what-is-geo",
        title: "What is GEO, and how is it different from SEO?",
        description: "GEO (Generative Engine Optimization) is the work of getting ChatGPT, Gemini and Claude to name your brand. What changes from SEO and where to start.",
        answer:
          "GEO (Generative Engine Optimization) is the work of making AI assistants such as ChatGPT, Gemini and Claude name and cite your brand when people ask them for a recommendation. SEO earns you a place in a list of links; GEO earns you a place inside the answer. Because answers change from one run to the next, GEO is measured as a rate over many questions, not as a single rank.",
      },
      de: {
        slug: "was-ist-geo",
        title: "Was ist GEO und wie unterscheidet es sich von SEO?",
        description: "GEO (Generative Engine Optimization) sorgt dafür, dass ChatGPT, Gemini und Claude Ihre Marke nennen. Was sich gegenüber SEO ändert und wo Sie anfangen.",
        answer:
          "GEO (Generative Engine Optimization) ist die Arbeit daran, dass KI-Assistenten wie ChatGPT, Gemini und Claude Ihre Marke nennen und zitieren, wenn jemand nach einer Empfehlung fragt. SEO bringt Sie in eine Liste von Links, GEO in die Antwort selbst. Weil sich Antworten bei jeder Anfrage ändern, misst man GEO als Quote über viele Fragen, nicht als einzelne Position.",
      },
      fr: {
        slug: "qu-est-ce-que-le-geo",
        title: "Qu’est-ce que le GEO et en quoi diffère-t-il du SEO ?",
        description: "Le GEO (Generative Engine Optimization) vise à ce que ChatGPT, Gemini et Claude citent votre marque. Ce qui change par rapport au SEO et par où commencer.",
        answer:
          "Le GEO (Generative Engine Optimization) consiste à faire en sorte que les assistants d’IA comme ChatGPT, Gemini et Claude citent votre marque quand on leur demande une recommandation. Le SEO vous place dans une liste de liens ; le GEO vous place dans la réponse elle-même. Comme les réponses changent d’une fois à l’autre, le GEO se mesure en taux sur de nombreuses questions, pas en position unique.",
      },
      es: {
        slug: "que-es-geo",
        title: "¿Qué es el GEO y en qué se diferencia del SEO?",
        description: "El GEO (Generative Engine Optimization) consiste en que ChatGPT, Gemini y Claude nombren tu marca. Qué cambia respecto al SEO y por dónde empezar.",
        answer:
          "El GEO (Generative Engine Optimization) es el trabajo de conseguir que asistentes de IA como ChatGPT, Gemini y Claude nombren y citen tu marca cuando alguien les pide una recomendación. El SEO te pone en una lista de enlaces; el GEO te pone dentro de la respuesta. Como las respuestas cambian en cada consulta, el GEO se mide como una tasa sobre muchas preguntas, no como una posición.",
      },
    },
  },
];

const byNewest = (a: Post, b: Post) => b.published.localeCompare(a.published) || a.id.localeCompare(b.id);

function localize(post: Post, locale: AppLocale): LocalizedPost | undefined {
  const t = post.translations[locale];
  if (!t) return undefined;
  const { id, cluster, published, updated } = post;
  return { id, cluster, published, ...(updated ? { updated } : {}), ...t, locale };
}

/** Posts available in a locale, newest first. */
export function postsFor(locale: AppLocale, posts: Post[] = POSTS): LocalizedPost[] {
  return [...posts].sort(byNewest).flatMap((p) => localize(p, locale) ?? []);
}

export function findPost(locale: AppLocale, slug: string, posts: Post[] = POSTS): LocalizedPost | undefined {
  return postsFor(locale, posts).find((p) => p.slug === slug);
}

/** Path of a post per available locale (REQ-3): only locales that have the translation. */
export function postPaths(id: string, posts: Post[] = POSTS): Partial<Record<AppLocale, string>> {
  const post = posts.find((p) => p.id === id);
  if (!post) return {};
  return Object.fromEntries(
    routing.locales.flatMap((l) => (post.translations[l] ? [[l, `/${l}/blog/${post.translations[l].slug}`]] : [])),
  );
}

/** Up to `max` other posts in the same locale, same cluster first (REQ-5). */
export function related(post: LocalizedPost, max = 3, posts: Post[] = POSTS): LocalizedPost[] {
  const others = postsFor(post.locale, posts).filter((p) => p.id !== post.id);
  return [...others.filter((p) => p.cluster === post.cluster), ...others.filter((p) => p.cluster !== post.cluster)].slice(0, max);
}
