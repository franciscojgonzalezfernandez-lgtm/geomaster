"use client";

import { useEffect, useId, useRef, useState, type KeyboardEvent, type ReactNode } from "react";

export type SelectOption = { value: string; label: string; lead?: ReactNode; lang?: string };

/**
 * The product's select (web-design REQ-23): a button that opens a list drawn with our tokens, in
 * place of the browser's own menu. It follows the ARIA "select-only combobox" pattern: arrows,
 * Home/End, type-ahead, Enter or Space to choose, Escape to leave. With `name` it also posts its
 * value in a form.
 */
export function Select({
  label,
  value,
  options,
  onChange,
  name,
  id,
  size = "md",
  hideLabel = false,
  disabled = false,
  align = "start",
}: {
  label: string;
  value: string;
  options: SelectOption[];
  onChange?: (value: string) => void;
  name?: string;
  id?: string;
  size?: "sm" | "md";
  hideLabel?: boolean;
  disabled?: boolean;
  align?: "start" | "end";
}) {
  const auto = useId();
  const base = id ?? auto;
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const [inner, setInner] = useState(value);
  const root = useRef<HTMLDivElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const typed = useRef({ text: "", at: 0 });

  // Controlled when the parent listens; otherwise the select keeps its own value (plain forms).
  const current = onChange ? value : inner;
  const selected = Math.max(0, options.findIndex((o) => o.value === current));

  useEffect(() => {
    if (!open) return;
    const away = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", away);
    return () => document.removeEventListener("pointerdown", away);
  }, [open]);

  useEffect(() => {
    if (open) list.current?.children[active]?.scrollIntoView({ block: "nearest" });
  }, [open, active]);

  const show = () => {
    setActive(selected);
    setOpen(true);
  };
  const choose = (i: number) => {
    const o = options[i];
    if (!o) return;
    setInner(o.value);
    setOpen(false);
    if (o.value !== current) onChange?.(o.value);
  };
  const typeAhead = (key: string) => {
    const now = Date.now();
    const text = (now - typed.current.at > 600 ? "" : typed.current.text) + key.toLowerCase();
    typed.current = { text, at: now };
    const from = open ? active : selected;
    const order = options.map((_, i) => (from + (text.length === 1 ? 1 : 0) + i) % options.length);
    const hit = order.find((i) => options[i].label.toLowerCase().startsWith(text));
    if (hit === undefined) return;
    if (open) setActive(hit);
    else choose(hit);
  };

  const onKeyDown = (e: KeyboardEvent<HTMLButtonElement>) => {
    if (e.altKey || e.ctrlKey || e.metaKey) return;
    const last = options.length - 1;
    if (!open) {
      if (["ArrowDown", "ArrowUp", "Enter", " "].includes(e.key)) {
        e.preventDefault();
        show();
      } else if (e.key.length === 1) {
        typeAhead(e.key);
      }
      return;
    }
    switch (e.key) {
      case "ArrowDown":
        e.preventDefault();
        setActive((a) => Math.min(last, a + 1));
        break;
      case "ArrowUp":
        e.preventDefault();
        setActive((a) => Math.max(0, a - 1));
        break;
      case "Home":
        e.preventDefault();
        setActive(0);
        break;
      case "End":
        e.preventDefault();
        setActive(last);
        break;
      case "Enter":
      case " ":
        e.preventDefault();
        choose(active);
        break;
      case "Escape":
        e.preventDefault();
        setOpen(false);
        break;
      case "Tab":
        choose(active);
        break;
      default:
        if (e.key.length === 1) typeAhead(e.key);
    }
  };

  const pad = size === "sm" ? "px-2.5 py-1 text-sm" : "px-3 py-2";
  return (
    <div ref={root} className="relative flex min-w-0 flex-col gap-1">
      <span id={`${base}-label`} className={hideLabel ? "sr-only" : size === "sm" ? "text-xs text-fg-3" : "text-sm font-medium"}>
        {label}
      </span>
      {name && <input type="hidden" name={name} value={current} />}
      <button
        type="button"
        id={base}
        role="combobox"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-controls={`${base}-list`}
        aria-labelledby={`${base}-label`}
        aria-activedescendant={open ? `${base}-opt-${active}` : undefined}
        disabled={disabled}
        onClick={() => (open ? setOpen(false) : show())}
        onKeyDown={onKeyDown}
        className={`flex min-w-28 items-center justify-between gap-2 rounded-sm border border-line-2 bg-panel text-left text-fg transition-colors duration-(--gm-dur-fast) hover:border-fg-3 focus-visible:border-you focus-visible:outline-none disabled:cursor-not-allowed disabled:opacity-60 ${pad} ${open ? "border-you" : ""}`}
      >
        <span className="flex min-w-0 items-center gap-2">
          {options[selected]?.lead}
          <span className="truncate" lang={options[selected]?.lang}>{options[selected]?.label}</span>
        </span>
        <svg aria-hidden="true" viewBox="0 0 12 12" className={`size-3 shrink-0 text-fg-3 transition-transform duration-(--gm-dur-fast) motion-reduce:transition-none ${open ? "rotate-180" : ""}`}>
          <path d="M2.5 4.5 6 8l3.5-3.5" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
      </button>
      <ul
        ref={list}
        id={`${base}-list`}
        role="listbox"
        aria-labelledby={`${base}-label`}
        hidden={!open}
        className={`absolute top-full z-30 mt-1 max-h-64 min-w-full overflow-y-auto rounded-sm border border-line-2 bg-panel py-1 text-sm ${align === "end" ? "right-0" : "left-0"}`}
      >
        {options.map((o, i) => (
          <li
            key={o.value || "all"}
            id={`${base}-opt-${i}`}
            role="option"
            lang={o.lang}
            aria-selected={i === selected}
            onPointerMove={() => setActive(i)}
            onClick={() => choose(i)}
            className={`flex cursor-pointer items-center gap-2 px-3 py-1.5 whitespace-nowrap ${i === active ? "bg-panel-2 text-fg" : "text-fg-2"} ${i === selected ? "font-semibold text-fg" : ""}`}
          >
            <svg aria-hidden="true" viewBox="0 0 12 12" className={`size-3 shrink-0 text-you ${i === selected ? "" : "invisible"}`}>
              <path d="m2 6.5 2.5 2.5L10 3.5" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
            </svg>
            {o.lead}
            {o.label}
          </li>
        ))}
      </ul>
    </div>
  );
}
