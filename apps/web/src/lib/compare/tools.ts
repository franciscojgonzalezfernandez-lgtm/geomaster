import { getPlan } from "@geomaster/plans";

import type { AppLocale } from "@/i18n/routing";

/** Text in every locale, or one string that reads the same in all (names, prices). */
export type Text = string | Record<AppLocale, string>;

export const text = (value: Text, locale: AppLocale): string => (typeof value === "string" ? value : value[locale]);

/** Comparison rows, in table order. Labels live in i18n (`Compare.rows.<row>`). */
export const ROWS = ["focus", "price", "prompts", "engines", "frequency", "markets", "ranges", "actions", "trial"] as const;
export type Row = (typeof ROWS)[number];

export interface Source {
  label: string;
  url: string;
}

export interface Tool {
  /** Stable id; the page slug is `geomaster-vs-<id>` in every locale. */
  id: string;
  name: string;
  url: string;
  /** ISO date the vendor's public pages were read. Every fact below is as of this date. */
  checked: string;
  /** Two or three honest sentences: what the tool is, who it suits, when GEOMASTER fits better. */
  summary: Record<AppLocale, string>;
  facts: Record<Row, Text>;
  sources: Source[];
}

const L = (en: string, de: string, fr: string, es: string): Record<AppLocale, string> => ({ en, de, fr, es });

const free = getPlan("free");
const starter = getPlan("starter");
const pro = getPlan("pro");

/** GEOMASTER's own column. Limits come from packages/plans (FR-BIL-03); features are only what ships today. */
export const GEOMASTER: Record<Row, Text> = {
  focus: L(
    "Swiss and DACH businesses; measures in English, German, French and Spanish",
    "Unternehmen in der Schweiz und im DACH-Raum; misst auf Englisch, Deutsch, Französisch und Spanisch",
    "Entreprises en Suisse et dans la région DACH ; mesure en anglais, allemand, français et espagnol",
    "Empresas de Suiza y la región DACH; mide en inglés, alemán, francés y español",
  ),
  price: L(
    `Closed beta, free by invitation. Planned at launch: Starter CHF ${starter.priceChfMonthly}/month, Pro CHF ${pro.priceChfMonthly}/month`,
    `Geschlossene Beta, kostenlos auf Einladung. Geplant zum Start: Starter CHF ${starter.priceChfMonthly}/Monat, Pro CHF ${pro.priceChfMonthly}/Monat`,
    `Bêta fermée, gratuite sur invitation. Prévu au lancement : Starter CHF ${starter.priceChfMonthly}/mois, Pro CHF ${pro.priceChfMonthly}/mois`,
    `Beta cerrada, gratis por invitación. Previsto en el lanzamiento: Starter CHF ${starter.priceChfMonthly}/mes, Pro CHF ${pro.priceChfMonthly}/mes`,
  ),
  prompts: L(
    `${starter.prompts} on Starter, ${pro.prompts} on Pro (a prompt in one language)`,
    `${starter.prompts} bei Starter, ${pro.prompts} bei Pro (ein Prompt in einer Sprache)`,
    `${starter.prompts} en Starter, ${pro.prompts} en Pro (un prompt dans une langue)`,
    `${starter.prompts} en Starter, ${pro.prompts} en Pro (un prompt en un idioma)`,
  ),
  engines: L(
    "ChatGPT, Gemini and Claude, all with web search on",
    "ChatGPT, Gemini und Claude, jeweils mit Websuche",
    "ChatGPT, Gemini et Claude, tous avec recherche web",
    "ChatGPT, Gemini y Claude, todos con búsqueda web",
  ),
  frequency: L("Weekly", "Wöchentlich", "Hebdomadaire", "Semanal"),
  markets: L(
    `Up to ${pro.languages} languages per project (EN, DE, FR, ES), plus country and region`,
    `Bis zu ${pro.languages} Sprachen pro Projekt (EN, DE, FR, ES), dazu Land und Region`,
    `Jusqu’à ${pro.languages} langues par projet (EN, DE, FR, ES), plus pays et région`,
    `Hasta ${pro.languages} idiomas por proyecto (EN, DE, FR, ES), más país y región`,
  ),
  ranges: L(
    "Yes: every rate and the GEO Score carry a 95% range; small samples show “not enough data”",
    "Ja: jede Quote und der GEO Score haben einen 95-%-Bereich; kleine Stichproben zeigen „zu wenig Daten“",
    "Oui : chaque taux et le GEO Score ont une fourchette à 95 % ; les petits échantillons affichent « données insuffisantes »",
    "Sí: cada tasa y el GEO Score llevan un rango del 95 %; las muestras pequeñas muestran «datos insuficientes»",
  ),
  actions: L(
    "Recommendations with literal evidence, checked against the next scans (before/after). Content drafts are coming",
    "Empfehlungen mit wörtlichen Belegen, in den nächsten Scans überprüft (vorher/nachher). Inhaltsentwürfe folgen",
    "Recommandations avec preuves textuelles, vérifiées lors des scans suivants (avant/après). Les brouillons de contenu arrivent",
    "Recomendaciones con evidencia literal, comprobadas en los siguientes escaneos (antes/después). Los borradores de contenido llegarán pronto",
  ),
  trial: L(
    `Free plan at launch: one scan of ${free.prompts} prompts on ChatGPT`,
    `Kostenloser Plan zum Start: ein Scan mit ${free.prompts} Prompts auf ChatGPT`,
    `Offre gratuite au lancement : un scan de ${free.prompts} prompts sur ChatGPT`,
    `Plan gratis en el lanzamiento: un escaneo de ${free.prompts} prompts en ChatGPT`,
  ),
};

const NOT_STATED = L("Not stated on its public pages", "Auf den öffentlichen Seiten nicht angegeben", "Non indiqué sur ses pages publiques", "No se indica en sus páginas públicas");

/** Named tools (specs/blog REQ-13). Facts are paraphrased from each vendor's own public pages on `checked`. */
export const TOOLS: Tool[] = [
  {
    id: "otterly",
    name: "Otterly.AI",
    url: "https://otterly.ai",
    checked: "2026-12-06",
    summary: L(
      "Otterly.AI is a self-serve AI search monitoring tool with daily tracking across many engines and a low entry price. It suits teams that want broad engine coverage and prompt research tools. GEOMASTER fits better if you need answers measured in Swiss languages with an error range on every number, and recommendations that are checked after you act.",
      "Otterly.AI ist ein Self-Service-Tool zur Überwachung der KI-Suche mit täglichem Tracking über viele Engines und günstigem Einstieg. Es passt zu Teams, die breite Engine-Abdeckung und Werkzeuge zur Prompt-Recherche wollen. GEOMASTER passt besser, wenn Sie Antworten in den Schweizer Sprachen mit Fehlerbereich bei jeder Zahl messen und Empfehlungen nach der Umsetzung überprüfen lassen wollen.",
      "Otterly.AI est un outil en libre-service de suivi de la recherche IA, avec un suivi quotidien sur de nombreux moteurs et un prix d’entrée bas. Il convient aux équipes qui veulent une large couverture de moteurs et des outils de recherche de prompts. GEOMASTER convient mieux si vous voulez des réponses mesurées dans les langues suisses, avec une marge d’erreur sur chaque chiffre, et des recommandations vérifiées après action.",
      "Otterly.AI es una herramienta de autoservicio para monitorizar la búsqueda con IA, con seguimiento diario en muchos motores y un precio de entrada bajo. Encaja con equipos que quieren cubrir muchos motores y herramientas de investigación de prompts. GEOMASTER encaja mejor si necesitas medir respuestas en los idiomas de Suiza con un margen de error en cada número, y recomendaciones que se comprueban después de actuar.",
    ),
    facts: {
      focus: L(
        "Marketing teams and agencies; unlimited countries and languages",
        "Marketing-Teams und Agenturen; unbegrenzt viele Länder und Sprachen",
        "Équipes marketing et agences ; pays et langues illimités",
        "Equipos de marketing y agencias; países e idiomas ilimitados",
      ),
      price: L(
        "Lite €29/month, Standard €189/month, Premium €489/month, Enterprise custom; 15% off yearly",
        "Lite 29 €/Monat, Standard 189 €/Monat, Premium 489 €/Monat, Enterprise individuell; 15 % Rabatt jährlich",
        "Lite 29 €/mois, Standard 189 €/mois, Premium 489 €/mois, Enterprise sur mesure ; −15 % à l’année",
        "Lite 29 €/mes, Standard 189 €/mes, Premium 489 €/mes, Enterprise a medida; 15 % de descuento anual",
      ),
      prompts: L("16 on Lite, 120 on Standard, 403 on Premium (credit-based)", "16 bei Lite, 120 bei Standard, 403 bei Premium (mit Credits)", "16 en Lite, 120 en Standard, 403 en Premium (par crédits)", "16 en Lite, 120 en Standard, 403 en Premium (por créditos)"),
      engines: L(
        "Up to 11 listed (incl. ChatGPT, Google AI Overviews and AI Mode, Perplexity, Gemini, Claude); plan cards say 4 of 7 per plan",
        "Bis zu 11 aufgeführt (u. a. ChatGPT, Google AI Overviews und AI Mode, Perplexity, Gemini, Claude); laut Plankarten 4 von 7 pro Plan",
        "Jusqu’à 11 listés (dont ChatGPT, Google AI Overviews et AI Mode, Perplexity, Gemini, Claude) ; 4 sur 7 par offre selon les fiches",
        "Hasta 11 en la lista (entre ellos ChatGPT, Google AI Overviews y AI Mode, Perplexity, Gemini, Claude); las fichas de plan dicen 4 de 7 por plan",
      ),
      frequency: L("Daily; weekly also on Premium", "Täglich; bei Premium auch wöchentlich", "Quotidien ; hebdomadaire aussi en Premium", "Diaria; semanal también en Premium"),
      markets: L("Unlimited countries and languages on every plan", "Unbegrenzt viele Länder und Sprachen in jedem Plan", "Pays et langues illimités dans chaque offre", "Países e idiomas ilimitados en todos los planes"),
      ranges: NOT_STATED,
      actions: L(
        "Recommendations (3 per week on Lite), GEO audit and content briefs",
        "Empfehlungen (3 pro Woche bei Lite), GEO-Audit und Content-Briefs",
        "Recommandations (3 par semaine en Lite), audit GEO et briefs de contenu",
        "Recomendaciones (3 por semana en Lite), auditoría GEO y briefs de contenido",
      ),
      trial: L("7-day free trial, no card", "7 Tage kostenlos testen, ohne Karte", "Essai gratuit de 7 jours, sans carte", "Prueba gratis de 7 días, sin tarjeta"),
    },
    sources: [
      { label: "otterly.ai/pricing", url: "https://otterly.ai/pricing" },
      { label: "otterly.ai", url: "https://otterly.ai" },
    ],
  },
  {
    id: "peec-ai",
    name: "Peec AI",
    url: "https://peec.ai",
    checked: "2026-12-06",
    summary: L(
      "Peec AI tracks prompts daily on a choice of three models per plan, in any number of languages, with source analytics and an agent that drafts fixes. It suits marketing teams with budget for daily data in several countries. GEOMASTER fits better if you are a Swiss SME that wants a lower monthly price, weekly measurement with error ranges, and recommendations verified scan by scan.",
      "Peec AI verfolgt Prompts täglich auf drei wählbaren Modellen pro Plan, in beliebig vielen Sprachen, mit Quellenanalyse und einem Agenten, der Korrekturen entwirft. Es passt zu Marketing-Teams mit Budget für tägliche Daten in mehreren Ländern. GEOMASTER passt besser, wenn Sie als Schweizer KMU einen tieferen Monatspreis, wöchentliche Messung mit Fehlerbereichen und Scan für Scan überprüfte Empfehlungen wollen.",
      "Peec AI suit les prompts chaque jour sur trois modèles au choix par offre, dans autant de langues que voulu, avec une analyse des sources et un agent qui rédige des corrections. Il convient aux équipes marketing qui ont le budget pour des données quotidiennes dans plusieurs pays. GEOMASTER convient mieux à une PME suisse qui veut un prix mensuel plus bas, une mesure hebdomadaire avec marges d’erreur et des recommandations vérifiées scan après scan.",
      "Peec AI sigue prompts a diario en tres modelos a elegir por plan, en tantos idiomas como quieras, con análisis de fuentes y un agente que redacta correcciones. Encaja con equipos de marketing con presupuesto para datos diarios en varios países. GEOMASTER encaja mejor si eres una pyme suiza que quiere un precio mensual más bajo, medición semanal con márgenes de error y recomendaciones verificadas escaneo a escaneo.",
    ),
    facts: {
      focus: L(
        "SEO and content teams, agencies; several countries",
        "SEO- und Content-Teams, Agenturen; mehrere Länder",
        "Équipes SEO et contenu, agences ; plusieurs pays",
        "Equipos de SEO y contenido, agencias; varios países",
      ),
      price: L(
        "Starter $95/month, Pro $245/month, Advanced $495/month, Enterprise custom; 15% off yearly",
        "Starter 95 $/Monat, Pro 245 $/Monat, Advanced 495 $/Monat, Enterprise individuell; 15 % Rabatt jährlich",
        "Starter 95 $/mois, Pro 245 $/mois, Advanced 495 $/mois, Enterprise sur mesure ; −15 % à l’année",
        "Starter 95 $/mes, Pro 245 $/mes, Advanced 495 $/mes, Enterprise a medida; 15 % de descuento anual",
      ),
      prompts: L("50 on Starter, 150 on Pro, 350 on Advanced", "50 bei Starter, 150 bei Pro, 350 bei Advanced", "50 en Starter, 150 en Pro, 350 en Advanced", "50 en Starter, 150 en Pro, 350 en Advanced"),
      engines: L(
        "3 models of your choice (incl. ChatGPT, Perplexity, Google AI Overviews and AI Mode, Gemini); more as paid add-ons; Claude and others on Enterprise",
        "3 Modelle nach Wahl (u. a. ChatGPT, Perplexity, Google AI Overviews und AI Mode, Gemini); weitere als kostenpflichtige Add-ons; Claude und andere bei Enterprise",
        "3 modèles au choix (dont ChatGPT, Perplexity, Google AI Overviews et AI Mode, Gemini) ; d’autres en option payante ; Claude et d’autres en Enterprise",
        "3 modelos a elegir (entre ellos ChatGPT, Perplexity, Google AI Overviews y AI Mode, Gemini); más como complementos de pago; Claude y otros en Enterprise",
      ),
      frequency: L("Daily", "Täglich", "Quotidien", "Diaria"),
      markets: L(
        "1 country on Starter, 3 on Pro and Advanced; unlimited languages",
        "1 Land bei Starter, 3 bei Pro und Advanced; unbegrenzt viele Sprachen",
        "1 pays en Starter, 3 en Pro et Advanced ; langues illimitées",
        "1 país en Starter, 3 en Pro y Advanced; idiomas ilimitados",
      ),
      ranges: NOT_STATED,
      actions: L(
        "Recommended actions and an agent that drafts briefs and page edits (credit-based)",
        "Empfohlene Maßnahmen und ein Agent, der Briefs und Seitenänderungen entwirft (mit Credits)",
        "Actions recommandées et un agent qui rédige briefs et modifications de pages (par crédits)",
        "Acciones recomendadas y un agente que redacta briefs y cambios de página (por créditos)",
      ),
      trial: L("Free trial (length not stated)", "Kostenlose Testphase (Dauer nicht angegeben)", "Essai gratuit (durée non indiquée)", "Prueba gratuita (duración no indicada)"),
    },
    sources: [
      { label: "peec.ai/pricing", url: "https://peec.ai/pricing" },
      { label: "peec.ai", url: "https://peec.ai" },
    ],
  },
  {
    id: "profound",
    name: "Profound",
    url: "https://www.tryprofound.com",
    checked: "2026-12-06",
    summary: L(
      "Profound is an enterprise AI visibility platform: daily tracking on up to ten answer engines, AI crawler and traffic analytics, shopping data, content agents, SSO and SOC 2, priced on request. It suits large brands with a dedicated team. GEOMASTER fits better if you are an SME or a Swiss company that wants a published price, four languages and error ranges on every metric.",
      "Profound ist eine KI-Sichtbarkeitsplattform für Konzerne: tägliches Tracking auf bis zu zehn Antwortmaschinen, Analyse von KI-Crawlern und -Traffic, Shopping-Daten, Content-Agenten, SSO und SOC 2, Preis auf Anfrage. Es passt zu großen Marken mit eigenem Team. GEOMASTER passt besser für KMU und Schweizer Unternehmen, die einen veröffentlichten Preis, vier Sprachen und Fehlerbereiche bei jeder Kennzahl wollen.",
      "Profound est une plateforme de visibilité IA pour grandes entreprises : suivi quotidien sur jusqu’à dix moteurs de réponse, analyse des robots et du trafic IA, données shopping, agents de contenu, SSO et SOC 2, prix sur demande. Elle convient aux grandes marques avec une équipe dédiée. GEOMASTER convient mieux à une PME ou une entreprise suisse qui veut un prix public, quatre langues et des marges d’erreur sur chaque métrique.",
      "Profound es una plataforma de visibilidad en IA para grandes empresas: seguimiento diario en hasta diez motores de respuesta, análisis de rastreadores y tráfico de IA, datos de shopping, agentes de contenido, SSO y SOC 2, con precio bajo consulta. Encaja con grandes marcas con un equipo dedicado. GEOMASTER encaja mejor si eres una pyme o una empresa suiza que quiere un precio publicado, cuatro idiomas y márgenes de error en cada métrica.",
    ),
    facts: {
      focus: L("Large brands (Enterprise plan only)", "Große Marken (nur Enterprise-Plan)", "Grandes marques (offre Enterprise uniquement)", "Grandes marcas (solo plan Enterprise)"),
      price: L(
        "Custom Enterprise pricing; Starter and Growth plans retired for brands in September 2026",
        "Individueller Enterprise-Preis; Starter- und Growth-Pläne seit September 2026 für Marken eingestellt",
        "Prix Enterprise sur mesure ; offres Starter et Growth retirées pour les marques en septembre 2026",
        "Precio Enterprise a medida; los planes Starter y Growth se retiraron para marcas en septiembre de 2026",
      ),
      prompts: L("Custom", "Individuell", "Sur mesure", "A medida"),
      engines: L(
        "Up to 10, incl. ChatGPT, Perplexity, Google AI Overviews and AI Mode, Gemini, Claude, DeepSeek",
        "Bis zu 10, u. a. ChatGPT, Perplexity, Google AI Overviews und AI Mode, Gemini, Claude, DeepSeek",
        "Jusqu’à 10, dont ChatGPT, Perplexity, Google AI Overviews et AI Mode, Gemini, Claude, DeepSeek",
        "Hasta 10, entre ellos ChatGPT, Perplexity, Google AI Overviews y AI Mode, Gemini, Claude, DeepSeek",
      ),
      frequency: L("Daily", "Täglich", "Quotidien", "Diaria"),
      markets: L("Custom languages and regions", "Sprachen und Regionen individuell", "Langues et régions sur mesure", "Idiomas y regiones a medida"),
      ranges: NOT_STATED,
      actions: L(
        "Content agents that generate posts and images (credit-based), plus agent and traffic analytics",
        "Content-Agenten, die Beiträge und Bilder erstellen (mit Credits), dazu Agenten- und Traffic-Analyse",
        "Agents de contenu qui génèrent articles et images (par crédits), plus analyse des agents et du trafic",
        "Agentes de contenido que generan publicaciones e imágenes (por créditos), más análisis de agentes y tráfico",
      ),
      trial: L("Demo on request", "Demo auf Anfrage", "Démo sur demande", "Demo bajo petición"),
    },
    sources: [
      { label: "tryprofound.com/pricing", url: "https://www.tryprofound.com/pricing" },
      { label: "tryprofound.com", url: "https://www.tryprofound.com" },
    ],
  },
  {
    id: "genscore",
    name: "GenScore",
    url: "https://www.genscore.es",
    checked: "2026-12-06",
    summary: L(
      "GenScore is a Spanish-language GEO tool with a 0–100 score, prioritized actions and generated FAQ, schema and briefs, at a low founder price. It suits Spanish-speaking businesses that want a simple start. GEOMASTER fits better if you sell in Switzerland or the DACH region and need answers measured in German, French and English, with error ranges on every number.",
      "GenScore ist ein spanischsprachiges GEO-Tool mit einem Score von 0 bis 100, priorisierten Maßnahmen und generierten FAQ, Schema und Briefs, zu einem tiefen Gründerpreis. Es passt zu spanischsprachigen Unternehmen, die einfach starten wollen. GEOMASTER passt besser, wenn Sie in der Schweiz oder im DACH-Raum verkaufen und Antworten auf Deutsch, Französisch und Englisch mit Fehlerbereich bei jeder Zahl messen müssen.",
      "GenScore est un outil GEO en espagnol avec un score de 0 à 100, des actions priorisées et des FAQ, schémas et briefs générés, à un prix fondateur bas. Il convient aux entreprises hispanophones qui veulent démarrer simplement. GEOMASTER convient mieux si vous vendez en Suisse ou dans la région DACH et devez mesurer les réponses en allemand, français et anglais, avec une marge d’erreur sur chaque chiffre.",
      "GenScore es una herramienta GEO en español con una puntuación de 0 a 100, acciones priorizadas y FAQ, schema y briefs generados, a un precio de fundador bajo. Encaja con negocios hispanohablantes que quieren empezar de forma sencilla. GEOMASTER encaja mejor si vendes en Suiza o en la región DACH y necesitas medir respuestas en alemán, francés e inglés, con un margen de error en cada número.",
    ),
    facts: {
      focus: L("Spanish-language site; measurement languages not stated", "Spanischsprachige Website; Messsprachen nicht angegeben", "Site en espagnol ; langues de mesure non indiquées", "Web en español; idiomas de medición no indicados"),
      price: L(
        "Starter €29/month (founder price €20), Pro €99/month (founder price €69), Agency custom; VAT included",
        "Starter 29 €/Monat (Gründerpreis 20 €), Pro 99 €/Monat (Gründerpreis 69 €), Agentur individuell; inkl. MwSt.",
        "Starter 29 €/mois (prix fondateur 20 €), Pro 99 €/mois (prix fondateur 69 €), Agence sur mesure ; TVA incluse",
        "Starter 29 €/mes (precio fundador 20 €), Pro 99 €/mes (precio fundador 69 €), Agencia a medida; IVA incluido",
      ),
      prompts: L("About 25 on Starter, about 100 on Pro", "Etwa 25 bei Starter, etwa 100 bei Pro", "Environ 25 en Starter, environ 100 en Pro", "Unos 25 en Starter, unos 100 en Pro"),
      engines: L(
        "ChatGPT, Gemini and Claude; Perplexity added on Pro and Agency",
        "ChatGPT, Gemini und Claude; Perplexity zusätzlich bei Pro und Agentur",
        "ChatGPT, Gemini et Claude ; Perplexity en plus en Pro et Agence",
        "ChatGPT, Gemini y Claude; Perplexity además en Pro y Agencia",
      ),
      frequency: L("Weekly on Starter, daily on Pro", "Wöchentlich bei Starter, täglich bei Pro", "Hebdomadaire en Starter, quotidien en Pro", "Semanal en Starter, diaria en Pro"),
      markets: NOT_STATED,
      ranges: NOT_STATED,
      actions: L(
        "Actions prioritized by impact; generated FAQ, JSON-LD schema, briefs and llms.txt; web audit",
        "Nach Wirkung priorisierte Maßnahmen; generierte FAQ, JSON-LD-Schema, Briefs und llms.txt; Website-Audit",
        "Actions priorisées par impact ; FAQ, schéma JSON-LD, briefs et llms.txt générés ; audit du site",
        "Acciones priorizadas por impacto; FAQ, schema JSON-LD, briefs y llms.txt generados; auditoría web",
      ),
      trial: L(
        "Free one-question ChatGPT check; pricing page says there is no free plan",
        "Kostenloser Check mit einer Frage an ChatGPT; laut Preisseite kein kostenloser Plan",
        "Test gratuit d’une question sur ChatGPT ; la page tarifs indique qu’il n’y a pas d’offre gratuite",
        "Comprobación gratis de una pregunta en ChatGPT; la página de precios dice que no hay plan gratuito",
      ),
    },
    sources: [
      { label: "genscore.es/pricing", url: "https://www.genscore.es/pricing" },
      { label: "genscore.es", url: "https://www.genscore.es" },
      { label: "genscore.es/gratis/aparece-mi-marca-en-chatgpt", url: "https://www.genscore.es/gratis/aparece-mi-marca-en-chatgpt" },
    ],
  },
];

export const compareSlug = (tool: Pick<Tool, "id">) => `geomaster-vs-${tool.id}`;

export const findTool = (slug: string, tools: Tool[] = TOOLS): Tool | undefined => tools.find((t) => compareSlug(t) === slug);
