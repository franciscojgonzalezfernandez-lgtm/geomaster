/** One question and its answer: a native disclosure, so it works without JavaScript (REQ-21). Motion lives in globals.css. */
export function Disclosure({ summary, children }: { summary: string; children: React.ReactNode }) {
  return (
    <details className="disclosure group border-b border-line-2">
      <summary className="flex min-h-11 cursor-pointer list-none items-center justify-between gap-4 py-3 font-semibold text-fg">
        {summary}
        <svg
          viewBox="0 0 16 16"
          aria-hidden="true"
          className="size-4 shrink-0 stroke-fg-3 stroke-2 group-open:rotate-45 motion-safe:transition-transform motion-safe:duration-(--gm-dur-mid) motion-safe:ease-out-expo"
        >
          <path d="M8 2v12M2 8h12" />
        </svg>
      </summary>
      <div className="pb-4 text-fg-2">{children}</div>
    </details>
  );
}
