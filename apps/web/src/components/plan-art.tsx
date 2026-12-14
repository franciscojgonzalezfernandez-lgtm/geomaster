import { getPlan, type PlanId } from "@geomaster/plans";

/**
 * Pictures for the settings pages (specs/web-design T14), drawn from the product's own instruments
 * with design tokens, so both themes work. Decorative: the same facts are in the text next to them.
 */

const ENGINES = 3;
const LANGUAGES = 4;
const C = 120;

const point = (r: number, deg: number) => {
  const a = ((deg - 90) * Math.PI) / 180;
  return `${(C + r * Math.cos(a)).toFixed(2)} ${(C + r * Math.sin(a)).toFixed(2)}`;
};

/** One engine x language cell: a slice of a ring. */
function cell(engine: number, language: number): string {
  const [from, to] = [engine * 120 + 2.5, (engine + 1) * 120 - 2.5];
  const inner = 30 + language * 21;
  const outer = inner + 17;
  return `M${point(inner, from)}A${inner} ${inner} 0 0 1 ${point(inner, to)}L${point(outer, to)}A${outer} ${outer} 0 0 0 ${point(outer, from)}Z`;
}

/**
 * The coverage dial: one sector per AI engine, one ring per language, lit where the plan measures.
 * With `from`, the cells that plan has and this one does not are drawn as dashed outlines.
 */
export function CoverageDial({ plan, from, className = "" }: { plan: PlanId; from?: PlanId; className?: string }) {
  const now = getPlan(plan);
  const before = from ? getPlan(from) : null;
  const cells = Array.from({ length: ENGINES * LANGUAGES }, (_, i) => {
    const [engine, language] = [Math.floor(i / LANGUAGES), i % LANGUAGES];
    const lit = engine < now.engines && language < now.languages;
    const lost = !lit && before !== null && engine < before.engines && language < before.languages;
    return { d: cell(engine, language), lit, lost, language };
  });
  return (
    <svg aria-hidden="true" viewBox="0 0 240 240" className={className}>
      <circle cx={C} cy={C} r="116" fill="var(--gm-panel-2)" stroke="var(--gm-line-2)" />
      {Array.from({ length: 36 }, (_, i) => (
        <path key={i} d={`M${point(116, i * 10)}L${point(i % 3 === 0 ? 111 : 113.5, i * 10)}`} stroke="var(--gm-line-2)" />
      ))}
      {cells.map((c) => (
        <path
          key={c.d}
          d={c.d}
          fill={c.lit ? "var(--gm-you)" : "none"}
          fillOpacity={c.lit ? 0.95 - c.language * 0.17 : undefined}
          stroke={c.lost ? "var(--gm-bad)" : c.lit ? "none" : "var(--gm-line-2)"}
          strokeWidth={c.lost ? 1.6 : 1}
          strokeDasharray={c.lost ? "4 3" : undefined}
        />
      ))}
      <circle cx={C} cy={C} r="20" fill="var(--gm-panel)" stroke="var(--gm-line-2)" />
      {now.consultingMinutesPerMonth ? (
        <g fill="none" stroke="var(--gm-fg)" strokeWidth="2">
          <circle cx={C} cy={C - 5} r="4.5" />
          <path d={`M${C - 9} ${C + 10}c1-6 4.5-8 9-8s8 2 9 8`} />
        </g>
      ) : (
        <circle cx={C} cy={C} r="5" fill="var(--gm-fg)" />
      )}
    </svg>
  );
}

/** Pages of results going into one file. */
export function ExportArt({ className = "" }: { className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 200 150" className={className} fill="none" strokeLinecap="round" strokeLinejoin="round">
      <g stroke="var(--gm-line-2)" fill="var(--gm-panel-2)">
        <path d="M22 26h58v72H22z" transform="rotate(-9 51 62)" />
        <path d="M54 18h58v72H54z" transform="rotate(-2 83 54)" />
      </g>
      <g transform="rotate(-2 83 54)">
        <path d="M62 74 73 60l10 7 20-27" stroke="var(--gm-you)" strokeWidth="3" />
        <path d="M62 30h24" stroke="var(--gm-fg-3)" strokeWidth="3" />
      </g>
      <path d="M124 44c22 0 30 10 30 26" stroke="var(--gm-fg-3)" strokeWidth="2" strokeDasharray="4 5" />
      <path d="m147 63 7 9 7-9" stroke="var(--gm-fg-3)" strokeWidth="2" />
      <path d="M112 84h76v54a6 6 0 0 1-6 6h-64a6 6 0 0 1-6-6z" fill="var(--gm-panel)" stroke="var(--gm-fg-2)" strokeWidth="2" />
      <path d="M112 84h76l-8-9h-60z" fill="var(--gm-panel-2)" stroke="var(--gm-fg-2)" strokeWidth="2" />
      <path d="M142 104c-5 0-5 4-5 6s0 5-4 5c4 0 4 3 4 5s0 6 5 6M158 104c5 0 5 4 5 6s0 5 4 5c-4 0-4 3-4 5s0 6-5 6" stroke="var(--gm-you)" strokeWidth="2.5" />
    </svg>
  );
}

/** The dial switched off: what deleting the account does. */
export function DialOffArt({ className = "" }: { className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 200 150" className={className} fill="none" strokeLinecap="round">
      <circle cx="100" cy="75" r="62" stroke="var(--gm-line-2)" strokeDasharray="5 6" strokeWidth="2" />
      <circle cx="100" cy="75" r="40" stroke="var(--gm-line-2)" strokeDasharray="5 6" strokeWidth="2" />
      <circle cx="100" cy="75" r="18" stroke="var(--gm-line-2)" strokeDasharray="5 6" strokeWidth="2" />
      <circle cx="100" cy="75" r="4" fill="var(--gm-bad)" />
      <path d="M100 75 142 33" stroke="var(--gm-bad)" strokeWidth="2.5" />
      <g stroke="var(--gm-fg-3)" strokeWidth="2">
        <circle cx="128" cy="92" r="4" />
        <circle cx="70" cy="50" r="4" />
        <circle cx="82" cy="112" r="4" />
      </g>
    </svg>
  );
}

/** A card and a receipt, for the payments card. */
export function PaymentsArt({ className = "" }: { className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 200 130" className={className} fill="none" strokeLinecap="round" strokeLinejoin="round">
      <path d="M118 12h58v96l-9.7-7-9.7 7-9.6-7-9.7 7-9.6-7-9.7 7z" fill="var(--gm-panel-2)" stroke="var(--gm-line-2)" strokeWidth="2" />
      <path d="M130 30h34M130 44h34M130 58h20" stroke="var(--gm-fg-3)" strokeWidth="3" />
      <g transform="rotate(-6 78 76)">
        <rect x="18" y="38" width="120" height="76" rx="8" fill="var(--gm-panel)" stroke="var(--gm-fg-2)" strokeWidth="2" />
        <path d="M18 54h120v14H18z" fill="var(--gm-fg-2)" />
        <path d="M32 96h30" stroke="var(--gm-fg-3)" strokeWidth="3" />
        <path d="m112 92 6 6 11-12" stroke="var(--gm-good)" strokeWidth="3" />
      </g>
    </svg>
  );
}
