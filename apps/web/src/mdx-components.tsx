import type { MDXComponents } from "mdx/types";

import { ui } from "@/components/ui/styles";

/** Article typography for blog MDX (specs/blog). Tokens only; headings start at h2 (the page owns h1). */
const components: MDXComponents = {
  h2: (props) => <h2 className="mt-6 font-display text-2xl font-bold tracking-wide text-fg" {...props} />,
  h3: (props) => <h3 className="mt-2 text-lg font-semibold text-fg" {...props} />,
  p: (props) => <p className="leading-relaxed text-fg-2" {...props} />,
  ul: (props) => <ul className="flex list-disc flex-col gap-2 pl-6 leading-relaxed text-fg-2 marker:text-you" {...props} />,
  ol: (props) => <ol className="flex list-decimal flex-col gap-2 pl-6 leading-relaxed text-fg-2 marker:font-data marker:text-you" {...props} />,
  strong: (props) => <strong className="font-semibold text-fg" {...props} />,
  a: (props) => <a className={`font-semibold text-you ${ui.link}`} {...props} />,
  pre: (props) => (
    // tabIndex: a scrollable region must be reachable by keyboard (WCAG 2.1.1).
    <pre tabIndex={0} className="overflow-x-auto rounded-md border border-line bg-panel-2 p-4 font-data text-sm leading-relaxed text-fg [&>code]:bg-transparent [&>code]:p-0" {...props} />
  ),
  code: (props) => <code className="rounded-sm bg-panel-2 px-1 py-0.5 font-data text-[0.9em] text-fg" {...props} />,
  blockquote: (props) => <blockquote className="border-l-2 border-you pl-4 text-fg-2 italic" {...props} />,
  table: (props) => (
    <div className="overflow-x-auto rounded-md border border-line">
      <table className="w-full border-collapse text-left text-sm" {...props} />
    </div>
  ),
  th: (props) => <th className="border-b border-line bg-panel-2 px-3 py-2 font-semibold text-fg" {...props} />,
  td: (props) => <td className="border-b border-line px-3 py-2 align-top text-fg-2" {...props} />,
};

export function useMDXComponents(): MDXComponents {
  return components;
}
