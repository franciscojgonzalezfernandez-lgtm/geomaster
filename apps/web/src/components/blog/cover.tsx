import type { ReactNode } from "react";

/**
 * Blog cover illustrations (specs/blog REQ-14). One per post id, drawn in SVG with no text, so the
 * same picture serves every locale. The page renders them inline with the design tokens (they follow
 * light/dark and cost no request); the Open Graph route renders them with fixed colours.
 */

export interface CoverPalette {
  bg: string;
  panel: string;
  line: string;
  grid: string;
  fg: string;
  muted: string;
  you: string;
  youInk: string;
  r1: string;
  r2: string;
  r3: string;
  good: string;
  bad: string;
}

/** Inline use: follows the theme through the CSS variables from packages/ui. */
export const THEME_PALETTE: CoverPalette = {
  bg: "var(--gm-panel-2)",
  panel: "var(--gm-panel)",
  line: "var(--gm-line-2)",
  grid: "var(--gm-grid)",
  fg: "var(--gm-fg)",
  muted: "var(--gm-neutral)",
  you: "var(--gm-you)",
  youInk: "var(--gm-you-ink)",
  r1: "var(--gm-rival-1)",
  r2: "var(--gm-rival-2)",
  r3: "var(--gm-rival-3)",
  good: "var(--gm-good)",
  bad: "var(--gm-bad)",
};

/** Image rendering (Open Graph): the dark token values, since CSS variables do not exist there. */
export const DARK_PALETTE: CoverPalette = {
  bg: "#081b24",
  panel: "#0f2935",
  line: "rgba(120,205,235,0.30)",
  grid: "rgba(120,205,235,0.08)",
  fg: "#e3f3f8",
  muted: "#5e7f8b",
  you: "#5cd6ff",
  youInk: "#03202b",
  r1: "#ffb64a",
  r2: "#e58af0",
  r3: "#8fe3b0",
  good: "#53d68e",
  bad: "#ff7f7f",
};

export const COVER_WIDTH = 1200;
export const COVER_HEIGHT = 630;

type Art = (p: CoverPalette) => ReactNode;

/* ---------- shared shapes ---------- */

const bar = (x: number, y: number, w: number, fill: string, h = 14, opacity = 1) => (
  <rect x={x} y={y} width={w} height={h} rx={h / 2} fill={fill} opacity={opacity} />
);

/** Four-point sparkle: the "AI" mark used across covers. */
const sparkle = (cx: number, cy: number, r: number, fill: string) => (
  <path
    d={`M${cx} ${cy - r} C${cx + r * 0.18} ${cy - r * 0.18} ${cx + r * 0.18} ${cy - r * 0.18} ${cx + r} ${cy} C${cx + r * 0.18} ${cy + r * 0.18} ${cx + r * 0.18} ${cy + r * 0.18} ${cx} ${cy + r} C${cx - r * 0.18} ${cy + r * 0.18} ${cx - r * 0.18} ${cy + r * 0.18} ${cx - r} ${cy} C${cx - r * 0.18} ${cy - r * 0.18} ${cx - r * 0.18} ${cy - r * 0.18} ${cx} ${cy - r}Z`}
    fill={fill}
  />
);

const check = (cx: number, cy: number, r: number, fill: string, ink: string) => (
  <g>
    <circle cx={cx} cy={cy} r={r} fill={fill} />
    <path d={`M${cx - r * 0.45} ${cy} L${cx - r * 0.1} ${cy + r * 0.35} L${cx + r * 0.5} ${cy - r * 0.35}`} fill="none" stroke={ink} strokeWidth={r * 0.28} strokeLinecap="round" strokeLinejoin="round" />
  </g>
);

const cross = (cx: number, cy: number, r: number, fill: string, ink: string) => (
  <g>
    <circle cx={cx} cy={cy} r={r} fill={fill} />
    <path d={`M${cx - r * 0.35} ${cy - r * 0.35} L${cx + r * 0.35} ${cy + r * 0.35} M${cx + r * 0.35} ${cy - r * 0.35} L${cx - r * 0.35} ${cy + r * 0.35}`} stroke={ink} strokeWidth={r * 0.28} strokeLinecap="round" />
  </g>
);

/** Chat bubble with its tail at the bottom left. */
const bubble = (x: number, y: number, w: number, h: number, p: CoverPalette, stroke = p.line) => (
  <g>
    <path d={`M${x + 28} ${y + h} L${x + 22} ${y + h + 34} L${x + 70} ${y + h}`} fill={p.panel} stroke={stroke} strokeWidth={3} strokeLinejoin="round" />
    <rect x={x} y={y} width={w} height={h} rx={28} fill={p.panel} stroke={stroke} strokeWidth={3} />
    <rect x={x + 24} y={y + h - 4} width={50} height={8} fill={p.panel} />
  </g>
);

/** One brand line in an answer: avatar dot and name bar. */
const brandRow = (x: number, y: number, w: number, color: string, p: CoverPalette, highlight = false) => (
  <g>
    {highlight && <rect x={x - 14} y={y - 22} width={w + 28} height={44} rx={14} fill={color} opacity={0.16} />}
    <circle cx={x + 12} cy={y} r={12} fill={color} />
    {bar(x + 36, y - 7, w - 36, highlight ? color : p.muted, 14, highlight ? 1 : 0.55)}
  </g>
);

const robot = (x: number, y: number, color: string, p: CoverPalette) => (
  <g>
    <line x1={x + 45} y1={y - 26} x2={x + 45} y2={y} stroke={color} strokeWidth={6} strokeLinecap="round" />
    <circle cx={x + 45} cy={y - 30} r={9} fill={color} />
    <rect x={x} y={y} width={90} height={76} rx={20} fill={color} />
    <rect x={x + 12} y={y + 18} width={66} height={32} rx={16} fill={p.panel} />
    <circle cx={x + 30} cy={y + 34} r={7} fill={color} />
    <circle cx={x + 60} cy={y + 34} r={7} fill={color} />
    <rect x={x + 10} y={y + 84} width={70} height={46} rx={14} fill={color} opacity={0.75} />
  </g>
);

/* ---------- one artwork per post ---------- */

const ART: Record<string, Art> = {
  /* Ten blue links on the left, one answer that names you on the right. */
  "what-is-geo": (p) => (
    <g>
      {Array.from({ length: 7 }, (_, i) => (
        <g key={i} opacity={1 - i * 0.11}>
          <rect x={110} y={112 + i * 60} width={26} height={26} rx={6} fill={p.muted} opacity={0.5} />
          {bar(152, 114 + i * 60, 260 - (i % 3) * 40, p.muted, 10, 0.7)}
          {bar(152, 130 + i * 60, 180 - (i % 2) * 50, p.muted, 8, 0.35)}
        </g>
      ))}
      <path d="M470 315 C 540 250, 600 380, 660 315" fill="none" stroke={p.you} strokeWidth={8} strokeLinecap="round" strokeDasharray="2 18" />
      <path d="M646 296 L672 314 L644 330" fill="none" stroke={p.you} strokeWidth={8} strokeLinecap="round" strokeLinejoin="round" />
      {bubble(700, 130, 400, 320, p, p.you)}
      {sparkle(752, 186, 22, p.you)}
      {bar(790, 180, 150, p.muted, 12, 0.45)}
      {brandRow(740, 262, 300, p.you, p, true)}
      {brandRow(740, 330, 250, p.r1, p)}
      {brandRow(740, 394, 210, p.r2, p)}
      {sparkle(1060, 262, 16, p.you)}
    </g>
  ),

  /* Three assistants answer; a magnifier finds you in the second. */
  "does-chatgpt-recommend-me": (p) => {
    const answers: { x: number; rot: number; you: number | null; colors: string[] }[] = [
      { x: 110, rot: -5, you: 0, colors: [p.r1, p.r2, p.r3] },
      { x: 450, rot: 0, you: 2, colors: [p.r2, p.r3, p.r1] },
      { x: 790, rot: 5, you: null, colors: [p.r3, p.r1, p.r2, p.muted] },
    ];
    return (
      <g>
        {answers.map((a, i) => {
          let other = 0;
          return (
            <g key={i} transform={`rotate(${a.rot} ${a.x + 150} 315)`}>
              {bubble(a.x, 140, 300, 330, p)}
              {sparkle(a.x + 44, 188, 16, i === 2 ? p.muted : p.you)}
              {Array.from({ length: 4 }, (_, r) => {
                const isYou = a.you === r;
                const color = isYou ? p.you : (a.colors[other++] ?? p.muted);
                return <g key={r}>{brandRow(a.x + 30, 250 + r * 58, 230 - (r % 2) * 40, color, p, isYou)}</g>;
              })}
              {i === 0 && check(a.x + 276, 250, 20, p.good, p.panel)}
              {i === 2 && cross(a.x + 276, 188, 20, p.bad, p.panel)}
            </g>
          );
        })}
        <circle cx={612} cy={366} r={78} fill={p.you} opacity={0.12} />
        <circle cx={612} cy={366} r={78} fill="none" stroke={p.fg} strokeWidth={14} />
        <line x1={668} y1={422} x2={735} y2={489} stroke={p.fg} strokeWidth={24} strokeLinecap="round" />
      </g>
    );
  },

  /* Five runs of the same question: your place moves, the range pins it down. */
  "why-ai-answers-change": (p) => {
    const youAt = [0, 2, null, 1, 3];
    const others = [p.r1, p.r2, p.r3, p.muted];
    const centers: [number, number][] = [];
    const cols = youAt.map((pos, c) => {
      const x = 100 + c * 150;
      return (
        <g key={c}>
          <rect x={x - 12} y={128} width={134} height={330} rx={18} fill={p.panel} stroke={p.line} strokeWidth={2} />
          {Array.from({ length: 5 }, (_, r) => {
            const y = 146 + r * 60;
            const isYou = pos === r;
            if (isYou) centers.push([x + 55, y + 21]);
            return <rect key={r} x={x} y={y} width={110} height={42} rx={10} fill={isYou ? p.you : others[(r + c) % others.length]} opacity={isYou ? 1 : 0.38} />;
          })}
          {pos === null && <rect x={x} y={474} width={110} height={42} rx={10} fill="none" stroke={p.you} strokeWidth={3} strokeDasharray="8 8" />}
        </g>
      );
    });
    return (
      <g>
        {cols}
        <polyline points={centers.map(([x, y]) => `${x},${y}`).join(" ")} fill="none" stroke={p.you} strokeWidth={5} strokeDasharray="4 12" strokeLinecap="round" />
        {centers.map(([x, y], i) => (
          <circle key={i} cx={x} cy={y} r={9} fill={p.youInk} stroke={p.you} strokeWidth={4} />
        ))}
        <line x1={1010} y1={120} x2={1010} y2={510} stroke={p.line} strokeWidth={4} strokeLinecap="round" />
        {Array.from({ length: 7 }, (_, i) => (
          <line key={i} x1={996} y1={130 + i * 62} x2={1024} y2={130 + i * 62} stroke={p.line} strokeWidth={3} />
        ))}
        <rect x={966} y={232} width={88} height={170} rx={16} fill={p.you} opacity={0.18} stroke={p.you} strokeWidth={4} />
        <line x1={950} y1={312} x2={1070} y2={312} stroke={p.you} strokeWidth={6} strokeLinecap="round" />
        <circle cx={1010} cy={312} r={18} fill={p.you} />
        <path d="M870 315 L930 315" stroke={p.you} strokeWidth={6} strokeLinecap="round" strokeDasharray="2 14" />
      </g>
    );
  },

  /* A 0–100 gauge at 42 with its range, and the five weighted axes below. */
  "geo-score": (p) => {
    const cx = 600;
    const cy = 420;
    const r = 250;
    const at = (s: number, radius = r) => {
      const t = Math.PI + (s / 100) * Math.PI;
      return [cx + radius * Math.cos(t), cy + radius * Math.sin(t)] as const;
    };
    const arc = (from: number, to: number) => {
      const [x1, y1] = at(from);
      const [x2, y2] = at(to);
      return `M${x1} ${y1} A${r} ${r} 0 0 1 ${x2} ${y2}`;
    };
    const [nx, ny] = at(42, r - 70);
    const axes = [
      { w: 35, c: p.you },
      { w: 20, c: p.r1 },
      { w: 20, c: p.r2 },
      { w: 15, c: p.r3 },
      { w: 10, c: p.muted },
    ];
    let x = 300;
    return (
      <g>
        <path d={arc(0, 100)} fill="none" stroke={p.line} strokeWidth={40} strokeLinecap="round" />
        <path d={arc(0, 42)} fill="none" stroke={p.you} strokeWidth={40} strokeLinecap="round" />
        <path d={arc(36, 48)} fill="none" stroke={p.you} strokeWidth={76} opacity={0.22} />
        {Array.from({ length: 11 }, (_, i) => {
          const [x1, y1] = at(i * 10, r + 40);
          const [x2, y2] = at(i * 10, r + (i % 5 === 0 ? 62 : 52));
          return <line key={i} x1={x1} y1={y1} x2={x2} y2={y2} stroke={p.muted} strokeWidth={4} strokeLinecap="round" />;
        })}
        <line x1={cx} y1={cy} x2={nx} y2={ny} stroke={p.fg} strokeWidth={12} strokeLinecap="round" />
        <circle cx={cx} cy={cy} r={26} fill={p.fg} />
        <circle cx={cx} cy={cy} r={10} fill={p.you} />
        {axes.map((a, i) => {
          const w = a.w * 6 - 8;
          const el = <rect key={i} x={x} y={500} width={w} height={34} rx={10} fill={a.c} opacity={i === 0 ? 1 : 0.8} />;
          x += a.w * 6;
          return el;
        })}
      </g>
    );
  },

  /* Prompt cards sorted into six intent piles; one being picked. */
  "choosing-prompts": (p) => {
    const colors = [p.you, p.r1, p.r2, p.r3, p.you, p.r1];
    const heights = [4, 3, 5, 2, 4, 3];
    return (
      <g>
        {heights.map((n, c) => {
          const x = 96 + c * 172;
          return (
            <g key={c}>
              <rect x={x} y={548} width={146} height={10} rx={5} fill={colors[c]} opacity={0.5} />
              {Array.from({ length: n }, (_, i) => {
                const y = 476 - i * 66;
                const tilt = ((i + c) % 3) - 1;
                return (
                  <g key={i} transform={`rotate(${tilt * 2.5} ${x + 73} ${y + 28})`}>
                    <rect x={x} y={y} width={146} height={56} rx={12} fill={p.panel} stroke={colors[c]} strokeWidth={3} />
                    <circle cx={x + 26} cy={y + 28} r={11} fill={colors[c]} opacity={0.85} />
                    {bar(x + 46, y + 18, 80 - (i % 2) * 22, p.muted, 8, 0.6)}
                    {bar(x + 46, y + 32, 56, p.muted, 8, 0.3)}
                  </g>
                );
              })}
            </g>
          );
        })}
        <g transform="rotate(-8 600 120)">
          <rect x={500} y={76} width={200} height={78} rx={16} fill={p.you} />
          {sparkle(540, 115, 16, p.youInk)}
          {bar(568, 100, 104, p.youInk, 10, 0.9)}
          {bar(568, 120, 72, p.youInk, 10, 0.6)}
        </g>
        <path d="M730 140 C 800 150, 820 190, 818 240" fill="none" stroke={p.you} strokeWidth={5} strokeDasharray="3 12" strokeLinecap="round" />
      </g>
    );
  },

  /* A wall with an open door: AI crawlers come in, one is turned away. */
  "ai-bots-robots-txt": (p) => (
    <g>
      {Array.from({ length: 9 }, (_, row) => {
        const y = 80 + row * 52;
        if (y > 220 && y < 400) return null;
        return (
          <g key={row}>
            <rect x={row % 2 ? 556 : 576} y={y} width={58} height={44} rx={6} fill={p.panel} stroke={p.line} strokeWidth={3} />
            <rect x={row % 2 ? 620 : 640} y={y} width={58} height={44} rx={6} fill={p.panel} stroke={p.line} strokeWidth={3} />
          </g>
        );
      })}
      <rect x={566} y={236} width={112} height={160} rx={12} fill={p.good} opacity={0.16} />
      <rect x={566} y={236} width={112} height={160} rx={12} fill="none" stroke={p.good} strokeWidth={5} strokeDasharray="12 10" />
      {robot(140, 120, p.r2, p)}
      {robot(330, 260, p.you, p)}
      {robot(150, 400, p.r1, p)}
      {cross(240, 100, 22, p.bad, p.panel)}
      <path d="M440 330 L540 316" stroke={p.you} strokeWidth={6} strokeLinecap="round" strokeDasharray="2 14" />
      {robot(800, 250, p.r3, p)}
      {robot(960, 300, p.you, p)}
      {check(1050, 270, 22, p.good, p.panel)}
      {check(890, 220, 22, p.good, p.panel)}
    </g>
  ),

  /* A markdown file feeding an AI: headings and links become an answer. */
  "llms-txt": (p) => (
    <g>
      <path d="M170 110 H452 L500 158 V530 H170 Z" fill={p.panel} stroke={p.line} strokeWidth={4} strokeLinejoin="round" />
      <path d="M452 110 V158 H500" fill="none" stroke={p.line} strokeWidth={4} strokeLinejoin="round" />
      <g stroke={p.you} strokeWidth={8} strokeLinecap="round">
        <line x1={214} y1={160} x2={208} y2={214} />
        <line x1={238} y1={160} x2={232} y2={214} />
        <line x1={200} y1={176} x2={250} y2={176} />
        <line x1={196} y1={198} x2={246} y2={198} />
      </g>
      {bar(270, 176, 150, p.fg, 16, 0.85)}
      {bar(206, 240, 250, p.muted, 10, 0.45)}
      {bar(206, 260, 200, p.muted, 10, 0.45)}
      {Array.from({ length: 5 }, (_, i) => (
        <g key={i}>
          <circle cx={214} cy={312 + i * 42} r={6} fill={p.muted} />
          {bar(232, 305 + i * 42, 120 + ((i * 37) % 90), p.you, 14, 0.9)}
        </g>
      ))}
      {Array.from({ length: 6 }, (_, i) => (
        <rect key={i} x={540 + i * 48} y={312 - Math.sin(i / 1.6) * 40} width={18} height={18} rx={4} fill={p.you} opacity={0.25 + i * 0.12} />
      ))}
      <circle cx={900} cy={318} r={170} fill="none" stroke={p.you} strokeWidth={2} opacity={0.3} />
      <circle cx={900} cy={318} r={130} fill="none" stroke={p.you} strokeWidth={3} opacity={0.5} />
      <circle cx={900} cy={318} r={90} fill={p.you} opacity={0.16} stroke={p.you} strokeWidth={5} />
      {sparkle(900, 318, 52, p.you)}
      {sparkle(1028, 196, 18, p.r1)}
      {sparkle(790, 460, 14, p.r2)}
    </g>
  ),

  /* Your business as an entity: facts linked around it, between braces. */
  "structured-data": (p) => {
    const cx = 600;
    const cy = 315;
    const nodes = [
      { a: -90, c: p.r1, icon: "star" },
      { a: -30, c: p.r2, icon: "pin" },
      { a: 30, c: p.r3, icon: "clock" },
      { a: 90, c: p.r1, icon: "coin" },
      { a: 150, c: p.r2, icon: "check" },
      { a: 210, c: p.r3, icon: "cal" },
    ] as const;
    const brace = (x: number, dir: 1 | -1) => (
      <path
        d={`M${x} 110 C${x - 50 * dir} 110 ${x - 40 * dir} 200 ${x - 40 * dir} 260 C${x - 40 * dir} 300 ${x - 60 * dir} 315 ${x - 80 * dir} 315 C${x - 60 * dir} 315 ${x - 40 * dir} 330 ${x - 40 * dir} 370 C${x - 40 * dir} 430 ${x - 50 * dir} 520 ${x} 520`}
        fill="none"
        stroke={p.line}
        strokeWidth={14}
        strokeLinecap="round"
      />
    );
    const icon = (kind: string, x: number, y: number) => {
      switch (kind) {
        case "star":
          return <path d={`M${x} ${y - 20} L${x + 6} ${y - 6} L${x + 20} ${y - 6} L${x + 9} ${y + 4} L${x + 13} ${y + 19} L${x} ${y + 10} L${x - 13} ${y + 19} L${x - 9} ${y + 4} L${x - 20} ${y - 6} L${x - 6} ${y - 6} Z`} fill={p.panel} />;
        case "pin":
          return (
            <g>
              <path d={`M${x} ${y + 22} C${x - 22} ${y} ${x - 18} ${y - 20} ${x} ${y - 20} C${x + 18} ${y - 20} ${x + 22} ${y} ${x} ${y + 22} Z`} fill={p.panel} />
              <circle cx={x} cy={y - 4} r={6} fill={p.r2} />
            </g>
          );
        case "clock":
          return (
            <g>
              <circle cx={x} cy={y} r={18} fill="none" stroke={p.panel} strokeWidth={5} />
              <path d={`M${x} ${y - 10} V${y} H${x + 9}`} fill="none" stroke={p.panel} strokeWidth={5} strokeLinecap="round" />
            </g>
          );
        case "coin":
          return (
            <g>
              <circle cx={x} cy={y} r={18} fill={p.panel} />
              <circle cx={x} cy={y} r={9} fill="none" stroke={p.r1} strokeWidth={4} />
            </g>
          );
        case "check":
          return <path d={`M${x - 14} ${y} L${x - 4} ${y + 11} L${x + 15} ${y - 11}`} fill="none" stroke={p.panel} strokeWidth={7} strokeLinecap="round" strokeLinejoin="round" />;
        default:
          return (
            <g>
              <rect x={x - 18} y={y - 15} width={36} height={32} rx={6} fill={p.panel} />
              <rect x={x - 18} y={y - 15} width={36} height={9} rx={3} fill={p.r3} opacity={0.6} />
            </g>
          );
      }
    };
    return (
      <g>
        {brace(260, 1)}
        {brace(940, -1)}
        {nodes.map((n, i) => {
          const t = (n.a * Math.PI) / 180;
          const x = cx + Math.cos(t) * 250;
          const y = cy + Math.sin(t) * 190;
          return (
            <g key={i}>
              <line x1={cx} y1={cy} x2={x} y2={y} stroke={n.c} strokeWidth={4} strokeDasharray="2 10" strokeLinecap="round" />
              <circle cx={x} cy={y} r={42} fill={n.c} />
              {icon(n.icon, x, y)}
            </g>
          );
        })}
        <rect x={cx - 110} y={cy - 62} width={220} height={124} rx={22} fill={p.you} />
        <circle cx={cx - 62} cy={cy} r={26} fill={p.youInk} opacity={0.9} />
        {bar(cx - 24, cy - 22, 110, p.youInk, 14, 0.95)}
        {bar(cx - 24, cy + 4, 80, p.youInk, 12, 0.6)}
        {bar(cx - 24, cy + 26, 96, p.youInk, 12, 0.6)}
      </g>
    );
  },
  /* Two offers side by side, checked row by row; the assistant cites the fair comparison. */
  "comparison-pages": (p) => {
    const rows = [
      [true, true],
      [true, false],
      [false, true],
      [true, true],
      [true, false],
    ];
    const panel = (x: number, color: string, col: 0 | 1) => (
      <g>
        <rect x={x} y={110} width={330} height={400} rx={24} fill={p.panel} stroke={p.line} strokeWidth={3} />
        <rect x={x} y={110} width={330} height={70} rx={24} fill={color} />
        <rect x={x} y={150} width={330} height={30} fill={color} />
        {bar(x + 28, 138, 150, p.panel, 14, 0.9)}
        {rows.map((r, i) => (
          <g key={i}>
            {bar(x + 28, 215 + i * 58, 170 - (i % 3) * 30, p.muted, 12, 0.5)}
            {r[col] ? check(x + 290, 221 + i * 58, 16, p.good, p.panel) : <line x1={x + 278} y1={221 + i * 58} x2={x + 302} y2={221 + i * 58} stroke={p.muted} strokeWidth={6} strokeLinecap="round" />}
          </g>
        ))}
      </g>
    );
    return (
      <g>
        {panel(160, p.you, 0)}
        {panel(710, p.r1, 1)}
        <circle cx={600} cy={310} r={62} fill={p.panel} stroke={p.you} strokeWidth={6} />
        <line x1={600} y1={278} x2={600} y2={340} stroke={p.fg} strokeWidth={6} strokeLinecap="round" />
        <line x1={566} y1={290} x2={634} y2={290} stroke={p.fg} strokeWidth={6} strokeLinecap="round" />
        <path d="M556 292 L546 318 H566 Z M644 292 L634 318 H654 Z" fill={p.fg} />
        <rect x={580} y={338} width={40} height={8} rx={4} fill={p.fg} />
        {sparkle(600, 80, 26, p.you)}
        <path d="M600 112 V240" stroke={p.you} strokeWidth={5} strokeDasharray="3 12" strokeLinecap="round" />
      </g>
    );
  },

  /* Mountains, a valley, your pin with the answer bubble above it. */
  "swiss-local-tourism": (p) => (
    <g>
      <path d="M0 560 L230 250 L330 370 L470 170 L640 430 L760 300 L930 520 L1050 330 L1200 520 V630 H0 Z" fill={p.muted} opacity={0.35} />
      <path d="M470 170 L520 245 L500 238 L478 262 L455 236 L430 230 Z" fill={p.panel} />
      <path d="M230 250 L262 293 L240 288 L226 304 L205 284 Z" fill={p.panel} />
      <path d="M1050 330 L1080 376 L1060 370 L1046 386 L1028 366 Z" fill={p.panel} />
      <path d="M0 630 L180 470 L360 560 L560 440 L760 560 L980 460 L1200 600 V630 Z" fill={p.muted} opacity={0.55} />
      {[
        [300, 500, p.r1],
        [860, 520, p.r2],
        [1010, 470, p.r3],
      ].map(([x, y, c], i) => (
        <g key={i}>
          <path d={`M${x} ${Number(y) + 28} C${Number(x) - 22} ${Number(y) + 4} ${Number(x) - 18} ${Number(y) - 18} ${x} ${Number(y) - 18} C${Number(x) + 18} ${Number(y) - 18} ${Number(x) + 22} ${Number(y) + 4} ${x} ${Number(y) + 28} Z`} fill={c as string} opacity={0.8} />
          <circle cx={x} cy={Number(y) - 2} r={7} fill={p.panel} />
        </g>
      ))}
      <path d="M640 520 C590 460 586 410 640 410 C694 410 690 460 640 520 Z" fill={p.you} />
      <circle cx={640} cy={445} r={16} fill={p.youInk} />
      <ellipse cx={640} cy={528} rx={34} ry={9} fill={p.fg} opacity={0.2} />
      {bubble(560, 160, 320, 190, p, p.you)}
      {sparkle(604, 206, 18, p.you)}
      {brandRow(596, 262, 250, p.you, p, true)}
      {brandRow(596, 316, 190, p.r1, p)}
    </g>
  ),

  /* One question, three languages, three different lists around a globe. */
  "multilingual-geo": (p) => {
    const orders = [
      [p.you, p.r1, p.r2],
      [p.r2, p.r3, p.you],
      [p.r1, p.you, p.r3],
    ];
    return (
      <g>
        <circle cx={600} cy={330} r={120} fill={p.panel} stroke={p.you} strokeWidth={6} />
        <ellipse cx={600} cy={330} rx={52} ry={120} fill="none" stroke={p.you} strokeWidth={4} opacity={0.7} />
        <line x1={480} y1={330} x2={720} y2={330} stroke={p.you} strokeWidth={4} opacity={0.7} />
        <path d="M494 270 Q600 300 706 270 M494 390 Q600 360 706 390" fill="none" stroke={p.you} strokeWidth={4} opacity={0.7} />
        {[
          [90, 120, 0],
          [850, 100, 1],
          [860, 380, 2],
        ].map(([x, y, i]) => (
          <g key={i}>
            <path d={`M${i === 0 ? x + 260 : x} ${y + 100} L${i === 0 ? 488 : 712} ${i === 2 ? 380 : 290}`} stroke={p.line} strokeWidth={4} strokeDasharray="3 10" strokeLinecap="round" />
            {bubble(x, y, 260, 200, p, orders[i]?.[0] === p.you ? p.you : p.line)}
            {(orders[i] ?? []).map((c, r) => (
              <g key={r}>{brandRow(x + 26, y + 52 + r * 52, 200 - r * 24, c, p, c === p.you)}</g>
            ))}
          </g>
        ))}
        {bubble(110, 400, 230, 120, p)}
        {bar(140, 436, 160, p.muted, 14, 0.6)}
        {bar(140, 466, 110, p.muted, 14, 0.4)}
        {sparkle(312, 430, 14, p.you)}
      </g>
    );
  },

  /* A checklist next to a chart whose bars carry their error ranges. */
  "choosing-geo-tool": (p) => {
    const bars = [
      { h: 190, e: 40, c: p.you },
      { h: 140, e: 55, c: p.r1 },
      { h: 230, e: 30, c: p.r2 },
      { h: 110, e: 60, c: p.r3 },
    ];
    return (
      <g>
        <rect x={140} y={100} width={360} height={440} rx={24} fill={p.panel} stroke={p.line} strokeWidth={3} />
        <rect x={250} y={80} width={140} height={44} rx={14} fill={p.you} />
        {Array.from({ length: 6 }, (_, i) => (
          <g key={i}>
            {i < 5 ? check(190, 180 + i * 60, 17, p.good, p.panel) : <circle cx={190} cy={180 + i * 60} r={15} fill="none" stroke={p.muted} strokeWidth={4} />}
            {bar(224, 173 + i * 60, 220 - (i % 3) * 40, p.muted, 14, i < 5 ? 0.6 : 0.3)}
          </g>
        ))}
        <line x1={620} y1={500} x2={1080} y2={500} stroke={p.line} strokeWidth={4} strokeLinecap="round" />
        {bars.map((b, i) => {
          const x = 660 + i * 105;
          const top = 500 - b.h;
          return (
            <g key={i}>
              <rect x={x} y={top} width={64} height={b.h} rx={10} fill={b.c} opacity={i === 0 ? 1 : 0.75} />
              <line x1={x + 32} y1={top - b.e} x2={x + 32} y2={top + b.e} stroke={p.fg} strokeWidth={5} strokeLinecap="round" />
              <line x1={x + 18} y1={top - b.e} x2={x + 46} y2={top - b.e} stroke={p.fg} strokeWidth={5} strokeLinecap="round" />
              <line x1={x + 18} y1={top + b.e} x2={x + 46} y2={top + b.e} stroke={p.fg} strokeWidth={5} strokeLinecap="round" />
            </g>
          );
        })}
        {sparkle(1060, 150, 22, p.you)}
      </g>
    );
  },

};

export const COVER_IDS = Object.keys(ART);

export function hasCover(id: string): boolean {
  return id in ART;
}

/** A post's cover. Decorative on the page (the title says what it is), so hidden from assistive tech. */
export function Cover({
  id,
  palette = THEME_PALETTE,
  className,
  width,
  height,
  slice = false,
}: {
  id: string;
  palette?: CoverPalette;
  className?: string;
  width?: number;
  height?: number;
  /** Fill a box of another shape by cropping instead of letterboxing. */
  slice?: boolean;
}) {
  const art = ART[id];
  if (!art) return null;
  const p = palette;
  const gid = `cv-${id}`;
  return (
    <svg viewBox={`0 0 ${COVER_WIDTH} ${COVER_HEIGHT}`} width={width} height={height} className={className} preserveAspectRatio={slice ? "xMidYMid slice" : "xMidYMid meet"} aria-hidden="true" focusable="false" xmlns="http://www.w3.org/2000/svg">
      <defs>
        <pattern id={`${gid}-grid`} width={30} height={30} patternUnits="userSpaceOnUse">
          <path d="M30 0 H0 V30" fill="none" stroke={p.grid} strokeWidth={2} />
        </pattern>
      </defs>
      <rect width={COVER_WIDTH} height={COVER_HEIGHT} fill={p.bg} />
      <rect width={COVER_WIDTH} height={COVER_HEIGHT} fill={`url(#${gid}-grid)`} />
      <circle cx={980} cy={90} r={260} fill={p.you} opacity={0.07} />
      <circle cx={160} cy={600} r={200} fill={p.r1} opacity={0.05} />
      {art(p)}
    </svg>
  );
}
