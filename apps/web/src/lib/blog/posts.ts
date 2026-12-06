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
  {
    id: "does-chatgpt-recommend-me",
    cluster: "fundamentals",
    published: "2026-12-05",
    translations: {
      en: {
        slug: "does-chatgpt-recommend-my-business",
        title: "Does ChatGPT recommend my business? Three ways to check",
        description: "Ask it yourself, look at the sources it cites, or measure it properly: three ways to find out whether ChatGPT, Gemini and Claude name your business.",
        answer:
          "Ask ChatGPT, Gemini and Claude the questions your customers ask, in a private window and in every language you sell in, and note who they name. Then open the sources they cite: those pages are your shortest route into the answer. One check is only a sample, so to know where you stand, repeat the same questions every week and read the result as a mention rate with a range.",
      },
      de: {
        slug: "empfiehlt-chatgpt-mein-unternehmen",
        title: "Empfiehlt ChatGPT mein Unternehmen? Drei Wege, es zu prüfen",
        description: "Selbst fragen, die zitierten Quellen prüfen oder richtig messen: drei Wege, um herauszufinden, ob ChatGPT, Gemini und Claude Ihr Unternehmen nennen.",
        answer:
          "Stellen Sie ChatGPT, Gemini und Claude die Fragen Ihrer Kundschaft, in einem privaten Fenster und in jeder Sprache, in der Sie verkaufen, und notieren Sie, wen sie nennen. Öffnen Sie dann die zitierten Quellen: Diese Seiten sind Ihr kürzester Weg in die Antwort. Ein einzelner Test ist nur eine Stichprobe. Wer wissen will, wo er steht, stellt jede Woche dieselben Fragen und liest das Ergebnis als Nennungsquote mit Bereich.",
      },
      fr: {
        slug: "chatgpt-recommande-t-il-mon-entreprise",
        title: "ChatGPT recommande-t-il mon entreprise ? Trois façons de vérifier",
        description: "Poser la question, regarder les sources citées ou mesurer correctement : trois façons de savoir si ChatGPT, Gemini et Claude citent votre entreprise.",
        answer:
          "Posez à ChatGPT, Gemini et Claude les questions de vos clients, dans une fenêtre privée et dans chaque langue où vous vendez, et notez qui ils citent. Ouvrez ensuite les sources citées : ces pages sont votre chemin le plus court vers la réponse. Un test isolé n’est qu’un échantillon ; pour savoir où vous en êtes, reposez les mêmes questions chaque semaine et lisez le résultat comme un taux de mention avec une marge.",
      },
      es: {
        slug: "chatgpt-recomienda-mi-negocio",
        title: "¿ChatGPT recomienda mi negocio? Tres formas de comprobarlo",
        description: "Pregúntalo tú, revisa las fuentes que cita o mídelo bien: tres formas de saber si ChatGPT, Gemini y Claude nombran tu negocio.",
        answer:
          "Hazle a ChatGPT, Gemini y Claude las preguntas que hacen tus clientes, en una ventana privada y en cada idioma en el que vendes, y apunta a quién nombran. Después abre las fuentes que citan: esas páginas son tu camino más corto hacia la respuesta. Una consulta suelta es solo una muestra; para saber dónde estás, repite las mismas preguntas cada semana y lee el resultado como una tasa de mención con margen.",
      },
    },
  },
  {
    id: "why-ai-answers-change",
    cluster: "measurement",
    published: "2026-12-05",
    translations: {
      en: {
        slug: "why-ai-answers-change",
        title: "Why AI gives a different list every time, and how to measure it anyway",
        description: "Ask ChatGPT the same question twice and the brands change. Why that happens, and how mention rates with confidence ranges turn the noise into data.",
        answer:
          "AI assistants pick each word with some randomness, search the web afresh for every question and change models often, so the same question can return a different list of brands. One answer is a sample, not a fact. Measure how often you are named across many answers and report that rate with a confidence range: named in 6 of 20 answers means roughly 15% to 52%; 60 of 200 narrows it to 24% to 37%.",
      },
      de: {
        slug: "warum-ki-antworten-sich-aendern",
        title: "Warum KI jedes Mal eine andere Liste liefert, und wie man trotzdem misst",
        description: "Stellen Sie ChatGPT zweimal dieselbe Frage, und die Marken wechseln. Warum das passiert und wie Nennungsquoten mit Bereich aus Rauschen Daten machen.",
        answer:
          "KI-Assistenten wählen jedes Wort mit etwas Zufall, suchen für jede Frage neu im Web und wechseln oft das Modell. Deshalb liefert dieselbe Frage verschiedene Markenlisten. Eine Antwort ist eine Stichprobe, keine Tatsache. Messen Sie, wie oft Sie über viele Antworten genannt werden, und geben Sie diese Quote mit Konfidenzbereich an: 6 von 20 Antworten heisst etwa 15 % bis 52 %, 60 von 200 nur noch 24 % bis 37 %.",
      },
      fr: {
        slug: "pourquoi-les-reponses-de-l-ia-changent",
        title: "Pourquoi l’IA donne une liste différente à chaque fois, et comment la mesurer quand même",
        description: "Posez deux fois la même question à ChatGPT et les marques changent. Pourquoi, et comment des taux de mention avec marge transforment le bruit en données.",
        answer:
          "Les assistants d’IA choisissent chaque mot avec une part de hasard, refont une recherche web à chaque question et changent souvent de modèle : la même question peut donc donner une autre liste de marques. Une réponse est un échantillon, pas un fait. Mesurez combien de fois vous êtes cité sur de nombreuses réponses et donnez ce taux avec une marge : 6 réponses sur 20, c’est environ 15 % à 52 % ; 60 sur 200, 24 % à 37 %.",
      },
      es: {
        slug: "por-que-cambian-las-respuestas-de-la-ia",
        title: "Por qué la IA da una lista distinta cada vez, y cómo medirla igualmente",
        description: "Pregunta dos veces lo mismo a ChatGPT y cambian las marcas. Por qué pasa y cómo las tasas de mención con margen convierten el ruido en datos.",
        answer:
          "Los asistentes de IA eligen cada palabra con algo de azar, vuelven a buscar en la web en cada pregunta y cambian de modelo a menudo, así que la misma pregunta puede devolver otra lista de marcas. Una respuesta es una muestra, no un hecho. Mide cuántas veces te nombran en muchas respuestas y da esa tasa con un margen: 6 de 20 respuestas es entre un 15 % y un 52 %; 60 de 200, entre un 24 % y un 37 %.",
      },
    },
  },
  {
    id: "geo-score",
    cluster: "measurement",
    published: "2026-12-05",
    translations: {
      en: {
        slug: "geo-score-explained",
        title: "The GEO Score: five axes and a confidence range",
        description: "How the GEO Score turns AI answers into one number from 0 to 100: presence, prominence, share of voice, authority and technical health, with a range.",
        answer:
          "The GEO Score is a number from 0 to 100 that sums up how visible a brand is in AI answers. It weights five axes: presence (35%), prominence (20%), share of voice (20%), authority (15%) and technical health (10%). GEOMASTER computes it over the last four weekly scans and always shows it with a 95% confidence range, so a small change is not mistaken for progress.",
      },
      de: {
        slug: "geo-score-erklaert",
        title: "Der GEO Score: fünf Achsen und ein Konfidenzbereich",
        description: "Wie der GEO Score KI-Antworten in eine Zahl von 0 bis 100 fasst: Präsenz, Prominenz, Share of Voice, Autorität und Technik, mit Bereich.",
        answer:
          "Der GEO Score ist eine Zahl von 0 bis 100, die zusammenfasst, wie sichtbar eine Marke in KI-Antworten ist. Er gewichtet fünf Achsen: Präsenz (35 %), Prominenz (20 %), Share of Voice (20 %), Autorität (15 %) und Technik (10 %). GEOMASTER berechnet ihn über die letzten vier wöchentlichen Scans und zeigt ihn immer mit einem 95-%-Konfidenzbereich, damit eine kleine Schwankung nicht als Fortschritt gilt.",
      },
      fr: {
        slug: "geo-score-explique",
        title: "Le GEO Score : cinq axes et une marge de confiance",
        description: "Comment le GEO Score résume les réponses de l’IA en un chiffre de 0 à 100 : présence, visibilité, part de voix, autorité et technique, avec une marge.",
        answer:
          "Le GEO Score est un chiffre de 0 à 100 qui résume la visibilité d’une marque dans les réponses de l’IA. Il pondère cinq axes : présence (35 %), visibilité (20 %), part de voix (20 %), autorité (15 %) et technique (10 %). GEOMASTER le calcule sur les quatre derniers scans hebdomadaires et l’affiche toujours avec une marge de confiance à 95 %, pour qu’une petite variation ne passe pas pour un progrès.",
      },
      es: {
        slug: "geo-score-explicado",
        title: "El GEO Score: cinco ejes y un margen de confianza",
        description: "Cómo el GEO Score resume las respuestas de la IA en un número de 0 a 100: presencia, prominencia, cuota de voz, autoridad y diagnóstico técnico.",
        answer:
          "El GEO Score es un número de 0 a 100 que resume lo visible que es una marca en las respuestas de la IA. Pondera cinco ejes: presencia (35 %), prominencia (20 %), cuota de voz (20 %), autoridad (15 %) y diagnóstico técnico (10 %). GEOMASTER lo calcula sobre los cuatro últimos escaneos semanales y lo muestra siempre con un margen de confianza del 95 %, para que una pequeña variación no pase por una mejora.",
      },
    },
  },
  {
    id: "choosing-prompts",
    cluster: "measurement",
    published: "2026-12-06",
    translations: {
      en: {
        slug: "choosing-prompts-to-track",
        title: "Choosing the prompts to track: the questions behind every GEO number",
        description: "Which questions to track in ChatGPT, Gemini and Claude: real customer wording, six kinds of intent, mostly unbranded, one list per language.",
        answer:
          "Track the questions your customers really ask, in their own words: 20 to 30 per language, spread over six intents (reviews, prices, use cases, alternatives, how-to and comparisons). Keep most of them free of your brand name, write each language's list from scratch instead of translating it, and keep the core list stable so its trend stays comparable.",
      },
      de: {
        slug: "prompts-auswaehlen",
        title: "Die richtigen Prompts wählen: die Fragen hinter jeder GEO-Zahl",
        description: "Welche Fragen Sie in ChatGPT, Gemini und Claude messen: echte Kundensprache, sechs Absichten, meist ohne Marke, eine Liste pro Sprache.",
        answer:
          "Messen Sie die Fragen, die Ihre Kundschaft wirklich stellt, in ihren eigenen Worten: 20 bis 30 pro Sprache, verteilt auf sechs Absichten (Bewertungen, Preise, Anwendungsfälle, Alternativen, Anleitungen und Vergleiche). Lassen Sie den Markennamen meist weg, schreiben Sie die Liste jeder Sprache neu, statt zu übersetzen, und halten Sie die Kernliste stabil, damit der Verlauf vergleichbar bleibt.",
      },
      fr: {
        slug: "choisir-les-prompts-a-suivre",
        title: "Choisir les prompts à suivre : les questions derrière chaque chiffre GEO",
        description: "Quelles questions suivre dans ChatGPT, Gemini et Claude : les mots des clients, six intentions, surtout sans marque, une liste par langue.",
        answer:
          "Suivez les questions que vos clients posent vraiment, avec leurs mots : 20 à 30 par langue, réparties sur six intentions (avis, prix, cas d’usage, alternatives, guides pratiques et comparaisons). Laissez votre marque hors de la plupart d’entre elles, rédigez la liste de chaque langue au lieu de la traduire et gardez la liste de base stable pour que sa tendance reste comparable.",
      },
      es: {
        slug: "elegir-los-prompts",
        title: "Cómo elegir los prompts: las preguntas detrás de cada número de GEO",
        description: "Qué preguntas seguir en ChatGPT, Gemini y Claude: con las palabras de tus clientes, seis intenciones, casi sin marca, una lista por idioma.",
        answer:
          "Sigue las preguntas que tus clientes hacen de verdad, con sus palabras: entre 20 y 30 por idioma, repartidas en seis intenciones (reseñas, precios, casos de uso, alternativas, cómo hacer y comparaciones). Deja tu marca fuera de la mayoría, escribe la lista de cada idioma en vez de traducirla y mantén estable la lista principal para que su tendencia siga siendo comparable.",
      },
    },
  },
  {
    id: "ai-bots-robots-txt",
    cluster: "playbooks",
    published: "2026-12-06",
    translations: {
      en: {
        slug: "ai-bots-robots-txt",
        title: "Which AI bots to let in through robots.txt",
        description: "Search, user and training bots from OpenAI, Anthropic, Google and Perplexity: which to allow in robots.txt, with a ready-made example.",
        answer:
          "Let AI search and user bots in, because they decide whether assistants can read and quote you today: OAI-SearchBot, ChatGPT-User, Claude-SearchBot, Claude-User, PerplexityBot and Perplexity-User. Training bots such as GPTBot and ClaudeBot are a business choice. Then check that your CDN or firewall does not block them anyway and that your key content is visible without JavaScript.",
      },
      de: {
        slug: "ki-bots-robots-txt",
        title: "Welche KI-Bots Sie in der robots.txt hereinlassen sollten",
        description: "Such-, Nutzer- und Trainings-Bots von OpenAI, Anthropic, Google und Perplexity: welche Sie in der robots.txt zulassen, mit fertigem Beispiel.",
        answer:
          "Lassen Sie KI-Such- und Nutzer-Bots herein, denn sie entscheiden, ob Assistenten Sie heute lesen und zitieren können: OAI-SearchBot, ChatGPT-User, Claude-SearchBot, Claude-User, PerplexityBot und Perplexity-User. Trainings-Bots wie GPTBot und ClaudeBot sind ein geschäftlicher Entscheid. Prüfen Sie danach, dass CDN oder Firewall sie nicht trotzdem sperren und dass Ihre wichtigsten Inhalte ohne JavaScript sichtbar sind.",
      },
      fr: {
        slug: "robots-ia-robots-txt",
        title: "Quels robots d’IA laisser entrer dans votre robots.txt",
        description: "Robots de recherche, utilisateur et d’entraînement d’OpenAI, Anthropic, Google et Perplexity : lesquels autoriser, avec un exemple prêt à l’emploi.",
        answer:
          "Laissez entrer les robots de recherche et utilisateur des IA, car ce sont eux qui décident si les assistants peuvent vous lire et vous citer aujourd’hui : OAI-SearchBot, ChatGPT-User, Claude-SearchBot, Claude-User, PerplexityBot et Perplexity-User. Les robots d’entraînement comme GPTBot et ClaudeBot relèvent d’un choix d’entreprise. Vérifiez ensuite que votre CDN ou votre pare-feu ne les bloque pas quand même et que vos contenus clés sont visibles sans JavaScript.",
      },
      es: {
        slug: "bots-de-ia-robots-txt",
        title: "Qué bots de IA dejar entrar en tu robots.txt",
        description: "Bots de búsqueda, de usuario y de entrenamiento de OpenAI, Anthropic, Google y Perplexity: cuáles permitir en robots.txt, con un ejemplo listo.",
        answer:
          "Deja entrar a los bots de búsqueda y de usuario de las IA, porque deciden si los asistentes pueden leerte y citarte hoy: OAI-SearchBot, ChatGPT-User, Claude-SearchBot, Claude-User, PerplexityBot y Perplexity-User. Los bots de entrenamiento, como GPTBot y ClaudeBot, son una decisión de negocio. Después comprueba que tu CDN o tu cortafuegos no los bloquea igualmente y que tu contenido clave se ve sin JavaScript.",
      },
    },
  },
  {
    id: "llms-txt",
    cluster: "playbooks",
    published: "2026-12-06",
    translations: {
      en: {
        slug: "llms-txt-guide",
        title: "llms.txt: a practical guide",
        description: "What llms.txt is, what it can and cannot do for AI visibility, the format, and a ready-to-adapt example for a local business.",
        answer:
          "llms.txt is a Markdown file at /llms.txt that gives language models a short summary of your site and links to its key pages: an H1 with your name, a one-paragraph summary, then sections of links. No major AI provider has confirmed using it in answers, but it takes an hour, does no harm and makes you state your key facts clearly.",
      },
      de: {
        slug: "llms-txt-anleitung",
        title: "llms.txt: eine praktische Anleitung",
        description: "Was llms.txt ist, was es für die KI-Sichtbarkeit leistet und was nicht, das Format und ein Beispiel für ein lokales Unternehmen zum Anpassen.",
        answer:
          "llms.txt ist eine Markdown-Datei unter /llms.txt, die Sprachmodellen eine kurze Zusammenfassung Ihrer Website und Links zu den wichtigsten Seiten gibt: eine H1 mit Ihrem Namen, eine Zusammenfassung in einem Absatz, dann Abschnitte mit Links. Kein grosser KI-Anbieter hat bestätigt, sie beim Antworten zu nutzen, aber sie kostet eine Stunde, schadet nicht und zwingt Sie, Ihre wichtigsten Fakten klar zu formulieren.",
      },
      fr: {
        slug: "guide-llms-txt",
        title: "llms.txt : un guide pratique",
        description: "Ce qu’est llms.txt, ce qu’il peut et ne peut pas faire pour votre visibilité dans l’IA, son format et un exemple à adapter pour un commerce local.",
        answer:
          "llms.txt est un fichier Markdown placé à /llms.txt qui donne aux modèles de langage un court résumé de votre site et des liens vers ses pages clés : un titre H1 avec votre nom, un résumé en un paragraphe, puis des sections de liens. Aucun grand fournisseur d’IA n’a confirmé l’utiliser pour répondre, mais il prend une heure, ne fait aucun tort et vous oblige à énoncer clairement vos faits essentiels.",
      },
      es: {
        slug: "guia-llms-txt",
        title: "llms.txt: guía práctica",
        description: "Qué es llms.txt, qué puede y qué no puede hacer por tu visibilidad en la IA, su formato y un ejemplo para adaptar a un negocio local.",
        answer:
          "llms.txt es un archivo Markdown en /llms.txt que da a los modelos de lenguaje un resumen breve de tu web y enlaces a sus páginas clave: un H1 con tu nombre, un resumen de un párrafo y después secciones de enlaces. Ningún gran proveedor de IA ha confirmado que lo use para responder, pero lleva una hora, no hace daño y te obliga a expresar con claridad tus datos clave.",
      },
    },
  },
  {
    id: "structured-data",
    cluster: "playbooks",
    published: "2026-12-06",
    translations: {
      en: {
        slug: "structured-data-ai-citations",
        title: "Structured data and AI citations: what schema.org markup really does",
        description: "How JSON-LD structured data helps search engines and AI assistants understand your business, which types matter, and an example to copy.",
        answer:
          "Structured data (JSON-LD with the schema.org vocabulary) states your business facts in a form machines cannot misread: name, address, hours, prices, reviews. It helps search engines, which AI assistants with web search rely on, and it forces you to publish clear facts. There is no public proof that assistants read it directly, so treat it as a foundation and mark up only what is visible on the page.",
      },
      de: {
        slug: "strukturierte-daten-ki",
        title: "Strukturierte Daten und KI-Zitate: was schema.org-Markup wirklich bewirkt",
        description: "Wie strukturierte Daten in JSON-LD Suchmaschinen und KI-Assistenten helfen, Ihr Unternehmen zu verstehen, welche Typen zählen, mit Beispiel.",
        answer:
          "Strukturierte Daten (JSON-LD mit dem Vokabular von schema.org) halten die Fakten Ihres Unternehmens so fest, dass Maschinen sie nicht missverstehen: Name, Adresse, Öffnungszeiten, Preise, Bewertungen. Sie helfen Suchmaschinen, auf die sich KI-Assistenten mit Websuche stützen, und zwingen Sie, klare Fakten zu veröffentlichen. Es gibt keinen öffentlichen Beleg, dass Assistenten sie direkt lesen: Sehen Sie sie als Fundament und zeichnen Sie nur aus, was auf der Seite sichtbar ist.",
      },
      fr: {
        slug: "donnees-structurees-ia",
        title: "Données structurées et citations par l’IA : ce que fait vraiment le balisage schema.org",
        description: "Comment les données structurées en JSON-LD aident moteurs de recherche et assistants d’IA à comprendre votre entreprise, avec un exemple à copier.",
        answer:
          "Les données structurées (du JSON-LD avec le vocabulaire de schema.org) énoncent les faits de votre entreprise sous une forme que les machines ne peuvent pas mal lire : nom, adresse, horaires, prix, avis. Elles aident les moteurs de recherche, sur lesquels s’appuient les assistants d’IA avec recherche web, et vous obligent à publier des faits clairs. Rien ne prouve publiquement que les assistants les lisent directement : voyez-les comme une fondation et ne balisez que ce qui est visible sur la page.",
      },
      es: {
        slug: "datos-estructurados-ia",
        title: "Datos estructurados y citas de la IA: lo que de verdad hace el marcado schema.org",
        description: "Cómo los datos estructurados en JSON-LD ayudan a buscadores y asistentes de IA a entender tu negocio, qué tipos importan y un ejemplo para copiar.",
        answer:
          "Los datos estructurados (JSON-LD con el vocabulario de schema.org) expresan los datos de tu negocio en un formato que las máquinas no pueden malinterpretar: nombre, dirección, horario, precios, reseñas. Ayudan a los buscadores, en los que se apoyan los asistentes de IA con búsqueda web, y te obligan a publicar datos claros. No hay pruebas públicas de que los asistentes los lean directamente: tómalos como unos cimientos y marca solo lo que se ve en la página.",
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
