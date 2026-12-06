import type { AppLocale } from "@/i18n/routing";

/** One term in one locale. `definition` is plain text: it is also the DefinedTerm description in JSON-LD. */
export interface TermTranslation {
  term: string;
  definition: string;
}

export interface GlossaryTerm {
  /** Stable id shared by all locales; also the anchor on the glossary page (`#<id>`). */
  id: string;
  /** Blog post id (lib/blog/posts.ts) that explains the term in depth. */
  post?: string;
  translations: Record<AppLocale, TermTranslation>;
}

/** A term in one locale, ready to render. */
export type LocalizedTerm = TermTranslation & { id: string; post?: string };

/** GEO glossary (specs/blog REQ-12). Every term exists in all four locales; the page sorts per locale. */
export const TERMS: GlossaryTerm[] = [
  {
    id: "geo",
    post: "what-is-geo",
    translations: {
      en: {
        term: "GEO (Generative Engine Optimization)",
        definition:
          "The work of getting AI assistants such as ChatGPT, Gemini and Claude to name and cite your brand in their answers. SEO earns a place in a list of links; GEO earns a place inside the answer.",
      },
      de: {
        term: "GEO (Generative Engine Optimization)",
        definition:
          "Die Arbeit daran, dass KI-Assistenten wie ChatGPT, Gemini und Claude Ihre Marke in ihren Antworten nennen und zitieren. SEO bringt einen Platz in einer Liste von Links, GEO einen Platz in der Antwort selbst.",
      },
      fr: {
        term: "GEO (Generative Engine Optimization)",
        definition:
          "Le travail qui consiste à faire citer votre marque par les assistants d’IA comme ChatGPT, Gemini et Claude dans leurs réponses. Le SEO vous place dans une liste de liens ; le GEO vous place dans la réponse elle-même.",
      },
      es: {
        term: "GEO (Generative Engine Optimization)",
        definition:
          "El trabajo de conseguir que asistentes de IA como ChatGPT, Gemini y Claude nombren y citen tu marca en sus respuestas. El SEO te da un sitio en una lista de enlaces; el GEO, un sitio dentro de la respuesta.",
      },
    },
  },
  {
    id: "aeo",
    post: "what-is-geo",
    translations: {
      en: {
        term: "AEO (Answer Engine Optimization)",
        definition:
          "Another name for optimizing content so that answer engines quote it directly. In practice it overlaps almost fully with GEO; GEO is the more common term for AI assistants.",
      },
      de: {
        term: "AEO (Answer Engine Optimization)",
        definition:
          "Ein anderer Name für die Optimierung von Inhalten, damit Antwortmaschinen sie direkt zitieren. In der Praxis deckt es sich fast ganz mit GEO; für KI-Assistenten ist GEO der gängigere Begriff.",
      },
      fr: {
        term: "AEO (Answer Engine Optimization)",
        definition:
          "Autre nom de l’optimisation des contenus pour que les moteurs de réponse les citent directement. En pratique, il recouvre presque entièrement le GEO ; pour les assistants d’IA, GEO est le terme le plus courant.",
      },
      es: {
        term: "AEO (Answer Engine Optimization)",
        definition:
          "Otro nombre para optimizar contenidos de modo que los motores de respuesta los citen directamente. En la práctica coincide casi del todo con el GEO; para asistentes de IA, GEO es el término más habitual.",
      },
    },
  },
  {
    id: "llm",
    translations: {
      en: {
        term: "Large language model (LLM)",
        definition:
          "The AI model behind an assistant such as ChatGPT, Gemini or Claude. It writes answers from what it learned in training and, when search is on, from pages it fetches for the question.",
      },
      de: {
        term: "Large Language Model (LLM)",
        definition:
          "Das KI-Modell hinter einem Assistenten wie ChatGPT, Gemini oder Claude. Es schreibt Antworten aus dem, was es im Training gelernt hat, und bei aktiver Suche aus Seiten, die es für die Frage abruft.",
      },
      fr: {
        term: "Grand modèle de langage (LLM)",
        definition:
          "Le modèle d’IA derrière un assistant comme ChatGPT, Gemini ou Claude. Il rédige ses réponses à partir de ce qu’il a appris à l’entraînement et, quand la recherche est active, des pages qu’il consulte pour la question.",
      },
      es: {
        term: "Modelo de lenguaje grande (LLM)",
        definition:
          "El modelo de IA que hay detrás de un asistente como ChatGPT, Gemini o Claude. Escribe las respuestas a partir de lo que aprendió en su entrenamiento y, con la búsqueda activada, de las páginas que consulta para la pregunta.",
      },
    },
  },
  {
    id: "grounding",
    post: "does-chatgpt-recommend-me",
    translations: {
      en: {
        term: "Grounding (web search)",
        definition:
          "When an assistant searches the web before it answers and bases the answer on the pages it finds, usually citing them. Grounded answers can name brands the model never saw in training, which is why your pages matter.",
      },
      de: {
        term: "Grounding (Websuche)",
        definition:
          "Wenn ein Assistent vor der Antwort im Web sucht und die Antwort auf die gefundenen Seiten stützt, meist mit Quellenangabe. Solche Antworten können Marken nennen, die das Modell im Training nie gesehen hat; deshalb zählen Ihre Seiten.",
      },
      fr: {
        term: "Grounding (recherche web)",
        definition:
          "Quand un assistant cherche sur le web avant de répondre et appuie sa réponse sur les pages trouvées, en général en les citant. Ces réponses peuvent nommer des marques que le modèle n’a jamais vues à l’entraînement : c’est pour cela que vos pages comptent.",
      },
      es: {
        term: "Grounding (búsqueda web)",
        definition:
          "Cuando un asistente busca en la web antes de responder y basa la respuesta en las páginas que encuentra, normalmente citándolas. Estas respuestas pueden nombrar marcas que el modelo nunca vio en su entrenamiento; por eso importan tus páginas.",
      },
    },
  },
  {
    id: "ai-crawler",
    post: "ai-bots-robots-txt",
    translations: {
      en: {
        term: "AI crawler",
        definition:
          "A bot that fetches web pages for an AI company: to build a search index (such as OAI-SearchBot), to read a page live for a user's question (such as ChatGPT-User) or to collect training data (such as GPTBot). robots.txt decides which ones may enter.",
      },
      de: {
        term: "KI-Crawler",
        definition:
          "Ein Bot, der Webseiten für ein KI-Unternehmen abruft: für einen Suchindex (etwa OAI-SearchBot), um eine Seite live für die Frage eines Nutzers zu lesen (etwa ChatGPT-User) oder für Trainingsdaten (etwa GPTBot). Die robots.txt entscheidet, welche hinein dürfen.",
      },
      fr: {
        term: "Robot d’IA (crawler)",
        definition:
          "Un robot qui récupère des pages web pour une entreprise d’IA : pour construire un index de recherche (comme OAI-SearchBot), pour lire une page en direct pour la question d’un utilisateur (comme ChatGPT-User) ou pour collecter des données d’entraînement (comme GPTBot). Le robots.txt décide lesquels peuvent entrer.",
      },
      es: {
        term: "Rastreador de IA (crawler)",
        definition:
          "Un bot que descarga páginas web para una empresa de IA: para construir un índice de búsqueda (como OAI-SearchBot), para leer una página en directo por la pregunta de un usuario (como ChatGPT-User) o para recopilar datos de entrenamiento (como GPTBot). El robots.txt decide cuáles pueden entrar.",
      },
    },
  },
  {
    id: "citation",
    post: "comparison-pages",
    translations: {
      en: {
        term: "Citation",
        definition:
          "A source link an assistant shows next to its answer. Being cited means the assistant used your page; being mentioned means it named your brand. You can have one without the other.",
      },
      de: {
        term: "Zitat (Quellenangabe)",
        definition:
          "Ein Quellenlink, den ein Assistent neben seiner Antwort zeigt. Zitiert werden heißt, der Assistent hat Ihre Seite genutzt; genannt werden heißt, er hat Ihre Marke erwähnt. Das eine geht ohne das andere.",
      },
      fr: {
        term: "Citation (source)",
        definition:
          "Un lien vers une source qu’un assistant affiche à côté de sa réponse. Être cité signifie que l’assistant a utilisé votre page ; être mentionné, qu’il a nommé votre marque. L’un peut aller sans l’autre.",
      },
      es: {
        term: "Cita (fuente citada)",
        definition:
          "Un enlace a una fuente que el asistente muestra junto a su respuesta. Que te citen significa que usó tu página; que te mencionen, que nombró tu marca. Puede pasar una cosa sin la otra.",
      },
    },
  },
  {
    id: "mention-rate",
    post: "does-chatgpt-recommend-me",
    translations: {
      en: {
        term: "Mention rate (presence)",
        definition:
          "The share of answers that name your brand, out of all answers to the questions you track. It is the basic GEO metric and weighs 35% in the GEO Score.",
      },
      de: {
        term: "Nennungsquote (Präsenz)",
        definition:
          "Der Anteil der Antworten, die Ihre Marke nennen, an allen Antworten auf die verfolgten Fragen. Sie ist die Grundkennzahl im GEO und zählt 35 % im GEO Score.",
      },
      fr: {
        term: "Taux de mention (présence)",
        definition:
          "La part des réponses qui nomment votre marque sur l’ensemble des réponses aux questions suivies. C’est la métrique GEO de base ; elle pèse 35 % dans le GEO Score.",
      },
      es: {
        term: "Tasa de mención (presencia)",
        definition:
          "La proporción de respuestas que nombran tu marca sobre todas las respuestas a las preguntas que sigues. Es la métrica GEO básica y pesa un 35 % en el GEO Score.",
      },
    },
  },
  {
    id: "prominence",
    post: "geo-score",
    translations: {
      en: {
        term: "Prominence",
        definition:
          "How high your brand appears when an answer names it. First place scores 100, second 80, third 60, down to 0 from sixth place. Weighs 20% in the GEO Score.",
      },
      de: {
        term: "Prominenz",
        definition:
          "Wie weit oben Ihre Marke steht, wenn eine Antwort sie nennt. Platz eins zählt 100, Platz zwei 80, Platz drei 60, ab Platz sechs 0. Zählt 20 % im GEO Score.",
      },
      fr: {
        term: "Prominence",
        definition:
          "La place de votre marque quand une réponse la nomme. La première place vaut 100, la deuxième 80, la troisième 60, jusqu’à 0 à partir de la sixième. Pèse 20 % dans le GEO Score.",
      },
      es: {
        term: "Prominencia",
        definition:
          "Lo arriba que aparece tu marca cuando una respuesta la nombra. El primer puesto vale 100, el segundo 80, el tercero 60, hasta 0 desde el sexto. Pesa un 20 % en el GEO Score.",
      },
    },
  },
  {
    id: "share-of-voice",
    post: "geo-score",
    translations: {
      en: {
        term: "Share of voice",
        definition:
          "Your mentions divided by all mentions of you and the competitors you track. It shows how much of the conversation in your category is about you. Weighs 20% in the GEO Score.",
      },
      de: {
        term: "Share of Voice",
        definition:
          "Ihre Nennungen geteilt durch alle Nennungen von Ihnen und den verfolgten Wettbewerbern. Zeigt, wie viel des Gesprächs in Ihrer Kategorie Sie betrifft. Zählt 20 % im GEO Score.",
      },
      fr: {
        term: "Part de voix",
        definition:
          "Vos mentions divisées par toutes les mentions de votre marque et des concurrents suivis. Elle montre quelle part de la conversation de votre catégorie vous concerne. Pèse 20 % dans le GEO Score.",
      },
      es: {
        term: "Cuota de voz",
        definition:
          "Tus menciones divididas entre todas las menciones tuyas y de los competidores que sigues. Muestra cuánto de la conversación de tu categoría trata de ti. Pesa un 20 % en el GEO Score.",
      },
    },
  },
  {
    id: "authority",
    post: "geo-score",
    translations: {
      en: {
        term: "Authority",
        definition:
          "Among answers that cite sources, the share that cite your own domain. When assistants quote your pages, they repeat your facts. Weighs 15% in the GEO Score.",
      },
      de: {
        term: "Autorität",
        definition:
          "Unter den Antworten mit Quellenangaben der Anteil, der Ihre eigene Domain zitiert. Zitieren Assistenten Ihre Seiten, wiederholen sie Ihre Fakten. Zählt 15 % im GEO Score.",
      },
      fr: {
        term: "Autorité",
        definition:
          "Parmi les réponses qui citent des sources, la part qui cite votre propre domaine. Quand les assistants citent vos pages, ils reprennent vos faits. Pèse 15 % dans le GEO Score.",
      },
      es: {
        term: "Autoridad",
        definition:
          "Entre las respuestas que citan fuentes, la proporción que cita tu propio dominio. Cuando los asistentes citan tus páginas, repiten tus datos. Pesa un 15 % en el GEO Score.",
      },
    },
  },
  {
    id: "geo-score",
    post: "geo-score",
    translations: {
      en: {
        term: "GEO Score",
        definition:
          "GEOMASTER's 0–100 summary of AI visibility: 35% presence, 20% prominence, 20% share of voice, 15% authority and 10% technical health, over the last four weekly scans and always shown with its 95% range.",
      },
      de: {
        term: "GEO Score",
        definition:
          "Die Zusammenfassung der KI-Sichtbarkeit von GEOMASTER auf einer Skala von 0 bis 100: 35 % Präsenz, 20 % Prominenz, 20 % Share of Voice, 15 % Autorität und 10 % technischer Zustand, über die letzten vier Wochenscans und immer mit 95-%-Bereich.",
      },
      fr: {
        term: "GEO Score",
        definition:
          "La synthèse de visibilité IA de GEOMASTER, de 0 à 100 : 35 % présence, 20 % prominence, 20 % part de voix, 15 % autorité et 10 % santé technique, sur les quatre derniers scans hebdomadaires et toujours avec sa fourchette à 95 %.",
      },
      es: {
        term: "GEO Score",
        definition:
          "El resumen de visibilidad en IA de GEOMASTER, de 0 a 100: 35 % presencia, 20 % prominencia, 20 % cuota de voz, 15 % autoridad y 10 % salud técnica, sobre los últimos cuatro escaneos semanales y siempre con su rango del 95 %.",
      },
    },
  },
  {
    id: "confidence-interval",
    post: "why-ai-answers-change",
    translations: {
      en: {
        term: "Confidence interval",
        definition:
          "The range a measured rate most likely falls in. 6 mentions in 20 answers is 30%, but the 95% interval runs from about 15% to 52%. GEOMASTER uses the Wilson method, which works well with small samples.",
      },
      de: {
        term: "Konfidenzintervall",
        definition:
          "Der Bereich, in dem eine gemessene Quote sehr wahrscheinlich liegt. 6 Nennungen in 20 Antworten sind 30 %, doch das 95-%-Intervall reicht von etwa 15 % bis 52 %. GEOMASTER nutzt die Wilson-Methode, die auch mit kleinen Stichproben gut funktioniert.",
      },
      fr: {
        term: "Intervalle de confiance",
        definition:
          "La fourchette dans laquelle un taux mesuré se situe très probablement. 6 mentions sur 20 réponses font 30 %, mais l’intervalle à 95 % va d’environ 15 % à 52 %. GEOMASTER utilise la méthode de Wilson, fiable même avec de petits échantillons.",
      },
      es: {
        term: "Intervalo de confianza",
        definition:
          "El rango en el que muy probablemente está una tasa medida. 6 menciones en 20 respuestas son un 30 %, pero el intervalo del 95 % va de un 15 % a un 52 % aproximadamente. GEOMASTER usa el método de Wilson, que funciona bien con muestras pequeñas.",
      },
    },
  },
  {
    id: "prompt",
    post: "choosing-prompts",
    translations: {
      en: {
        term: "Prompt (tracked question)",
        definition:
          "A question your customers would ask an assistant, such as \"best ski school in Flumserberg\", that you ask every scan to measure your visibility. Good prompt sets cover the intents that lead to a purchase, in each language you sell in.",
      },
      de: {
        term: "Prompt (verfolgte Frage)",
        definition:
          "Eine Frage, die Ihre Kundschaft einem Assistenten stellen würde, etwa „beste Skischule in Flumserberg“, und die bei jedem Scan gestellt wird, um Ihre Sichtbarkeit zu messen. Gute Prompt-Sets decken die kaufnahen Absichten in jeder Verkaufssprache ab.",
      },
      fr: {
        term: "Prompt (question suivie)",
        definition:
          "Une question que vos clients poseraient à un assistant, comme « meilleure école de ski à Flumserberg », posée à chaque scan pour mesurer votre visibilité. Un bon ensemble de prompts couvre les intentions qui mènent à l’achat, dans chaque langue où vous vendez.",
      },
      es: {
        term: "Prompt (pregunta seguida)",
        definition:
          "Una pregunta que tus clientes harían a un asistente, como «mejor escuela de esquí en Flumserberg», que se lanza en cada escaneo para medir tu visibilidad. Un buen conjunto de prompts cubre las intenciones que llevan a comprar, en cada idioma en el que vendes.",
      },
    },
  },
  {
    id: "entity-resolution",
    translations: {
      en: {
        term: "Entity resolution",
        definition:
          "Recognizing that different spellings refer to the same brand, such as \"Alpine Snow School\" and \"alpinesnowschool.ch\", so every mention is counted once and under the right name.",
      },
      de: {
        term: "Entitätsauflösung",
        definition:
          "Das Erkennen, dass verschiedene Schreibweisen dieselbe Marke meinen, etwa „Alpine Snow School“ und „alpinesnowschool.ch“, damit jede Nennung einmal und unter dem richtigen Namen gezählt wird.",
      },
      fr: {
        term: "Résolution d’entités",
        definition:
          "Le fait de reconnaître que des graphies différentes désignent la même marque, comme « Alpine Snow School » et « alpinesnowschool.ch », pour compter chaque mention une seule fois et sous le bon nom.",
      },
      es: {
        term: "Resolución de entidades",
        definition:
          "Reconocer que distintas formas de escribir un nombre se refieren a la misma marca, como «Alpine Snow School» y «alpinesnowschool.ch», para contar cada mención una sola vez y con el nombre correcto.",
      },
    },
  },
  {
    id: "llms-txt",
    post: "llms-txt",
    translations: {
      en: {
        term: "llms.txt",
        definition:
          "A Markdown file at the root of a website (/llms.txt) that tells AI tools what the site is about and links its most useful pages. It is a proposed standard; support among assistants is still limited.",
      },
      de: {
        term: "llms.txt",
        definition:
          "Eine Markdown-Datei im Stammverzeichnis einer Website (/llms.txt), die KI-Werkzeugen sagt, worum es auf der Website geht, und die nützlichsten Seiten verlinkt. Ein vorgeschlagener Standard; die Unterstützung durch Assistenten ist noch begrenzt.",
      },
      fr: {
        term: "llms.txt",
        definition:
          "Un fichier Markdown à la racine d’un site (/llms.txt) qui indique aux outils d’IA de quoi parle le site et renvoie vers ses pages les plus utiles. C’est un standard proposé ; sa prise en charge par les assistants reste limitée.",
      },
      es: {
        term: "llms.txt",
        definition:
          "Un archivo Markdown en la raíz de un sitio web (/llms.txt) que explica a las herramientas de IA de qué trata el sitio y enlaza sus páginas más útiles. Es un estándar propuesto; los asistentes todavía lo admiten de forma limitada.",
      },
    },
  },
  {
    id: "structured-data",
    post: "structured-data",
    translations: {
      en: {
        term: "Structured data (JSON-LD)",
        definition:
          "Machine-readable facts about a page, written in the Schema.org vocabulary and usually embedded as JSON-LD: who you are, what you sell, prices, opening hours, FAQs. It makes your facts easy for search engines and assistants to read correctly.",
      },
      de: {
        term: "Strukturierte Daten (JSON-LD)",
        definition:
          "Maschinenlesbare Fakten zu einer Seite im Schema.org-Vokabular, meist als JSON-LD eingebettet: wer Sie sind, was Sie verkaufen, Preise, Öffnungszeiten, FAQs. So lesen Suchmaschinen und Assistenten Ihre Fakten richtig.",
      },
      fr: {
        term: "Données structurées (JSON-LD)",
        definition:
          "Des faits lisibles par machine sur une page, écrits dans le vocabulaire Schema.org et en général intégrés en JSON-LD : qui vous êtes, ce que vous vendez, prix, horaires, FAQ. Moteurs de recherche et assistants lisent ainsi vos faits correctement.",
      },
      es: {
        term: "Datos estructurados (JSON-LD)",
        definition:
          "Datos legibles por máquina sobre una página, escritos con el vocabulario Schema.org y normalmente incrustados como JSON-LD: quién eres, qué vendes, precios, horarios, preguntas frecuentes. Así buscadores y asistentes leen tus datos correctamente.",
      },
    },
  },
  {
    id: "hreflang",
    post: "multilingual-geo",
    translations: {
      en: {
        term: "hreflang",
        definition:
          "An HTML attribute that links the language versions of a page, so search engines show German readers the German page and French readers the French one. Essential for multilingual sites in Switzerland.",
      },
      de: {
        term: "hreflang",
        definition:
          "Ein HTML-Attribut, das die Sprachversionen einer Seite verknüpft, damit Suchmaschinen deutschsprachigen Lesern die deutsche und französischsprachigen die französische Seite zeigen. Unverzichtbar für mehrsprachige Websites in der Schweiz.",
      },
      fr: {
        term: "hreflang",
        definition:
          "Un attribut HTML qui relie les versions linguistiques d’une page, pour que les moteurs de recherche montrent la page allemande aux germanophones et la page française aux francophones. Indispensable pour les sites multilingues en Suisse.",
      },
      es: {
        term: "hreflang",
        definition:
          "Un atributo HTML que enlaza las versiones de una página en cada idioma, para que los buscadores muestren la página alemana a quien lee en alemán y la francesa a quien lee en francés. Imprescindible para webs multilingües en Suiza.",
      },
    },
  },
  {
    id: "comparison-page",
    post: "comparison-pages",
    translations: {
      en: {
        term: "Comparison page",
        definition:
          "A page that compares options side by side, such as you versus a competitor or the choices in your category, with honest criteria and dates. Assistants often cite such pages when people ask which option to pick.",
      },
      de: {
        term: "Vergleichsseite",
        definition:
          "Eine Seite, die Optionen nebeneinanderstellt, etwa Sie und einen Wettbewerber oder die Angebote Ihrer Kategorie, mit ehrlichen Kriterien und Datum. Assistenten zitieren solche Seiten oft, wenn jemand fragt, welche Option er wählen soll.",
      },
      fr: {
        term: "Page comparative",
        definition:
          "Une page qui compare des options côte à côte, par exemple vous et un concurrent ou les offres de votre catégorie, avec des critères honnêtes et datés. Les assistants citent souvent ces pages quand on leur demande quelle option choisir.",
      },
      es: {
        term: "Página comparativa",
        definition:
          "Una página que compara opciones lado a lado, como tú frente a un competidor o las alternativas de tu categoría, con criterios honestos y fechados. Los asistentes suelen citarlas cuando alguien pregunta qué opción elegir.",
      },
    },
  },
];

/** The glossary in one locale, sorted alphabetically with that locale's collation. */
export function termsFor(locale: AppLocale, terms: GlossaryTerm[] = TERMS): LocalizedTerm[] {
  const collator = new Intl.Collator(locale, { sensitivity: "base" });
  return terms
    .map((t) => ({ id: t.id, post: t.post, ...t.translations[locale] }))
    .sort((a, b) => collator.compare(a.term, b.term));
}
