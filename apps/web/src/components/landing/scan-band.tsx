/**
 * Dark "how a scan works" band (REQ-15, REQ-16). It grows into place as it scrolls in, with transform
 * only, where scroll-driven animations exist; elsewhere, and under reduced motion, it is simply there.
 */
export function ScanBand({ id, title, steps }: { id: string; title: string; steps: { title: string; body: string }[] }) {
  return (
    <section aria-labelledby={id} className="px-4 py-16 sm:px-6">
      <div className="scan-band mx-auto max-w-6xl rounded-[24px] bg-fg p-8 text-bg sm:p-12">
        <h2 id={id} className="font-display text-3xl font-bold uppercase sm:text-4xl">
          {title}
        </h2>
        <ol className="mt-8 grid gap-8 sm:grid-cols-2 lg:grid-cols-4">
          {steps.map((step, i) => (
            <li key={step.title} className="flex flex-col gap-2">
              <span aria-hidden="true" className="font-data text-sm">
                {String(i + 1).padStart(2, "0")}
              </span>
              <h3 className="font-display text-xl font-semibold uppercase">{step.title}</h3>
              <p className="text-bg/85">{step.body}</p>
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}
