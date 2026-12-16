/**
 * Statement that fills in word by word as it scrolls through the viewport (REQ-15, REQ-16). The text is
 * served whole in full ink; only browsers with scroll-driven animations, and no reduced motion, start
 * each word in the secondary ink and fade a full-ink copy (CSS generated content, empty alt text) over it.
 */
export function Statement({ id, text }: { id: string; text: string }) {
  return (
    <section aria-labelledby={id} className="mx-auto max-w-4xl px-4 py-16 sm:px-6 lg:py-24">
      <p id={id} className="statement font-display text-3xl leading-tight font-semibold uppercase sm:text-4xl lg:text-5xl">
        {text.split(/\s+/).map((word, i) => (
          <span key={i}>
            <span data-w={word}>{word}</span>{" "}
          </span>
        ))}
      </p>
    </section>
  );
}
