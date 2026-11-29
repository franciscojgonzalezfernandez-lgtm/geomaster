#!/usr/bin/env python3
"""Builds a self-contained review page for the extractor eval dataset (extraction-analysis T8).

Usage: python3 src/eval/review/review_page.py [dataset.jsonl] [out.html]
Defaults: src/eval/resources/extractor/dataset-v1.jsonl -> build/eval/review-v1.html

The page embeds the dataset, highlights each labelled brand in the answer, lets the reviewer edit,
add, delete and reorder labels, mark each answer reviewed, and exports the result as JSONL. Edits
are kept in the browser's localStorage until exported. Nothing is sent anywhere.
"""
import json
import pathlib
import sys

src = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "src/eval/resources/extractor/dataset-v1.jsonl")
out = pathlib.Path(sys.argv[2] if len(sys.argv) > 2 else "build/eval/review-v1.html")
rows = [json.loads(l) for l in src.read_text(encoding="utf-8").splitlines() if l.strip()]
data = json.dumps(rows, ensure_ascii=False).replace("</", "<\\/")

PAGE = r"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Eval label review</title>
<style>
:root{--bg:#fbfbfa;--fg:#1d1d1b;--mut:#6b6b66;--line:#e3e2dd;--card:#fff;--acc:#2f5bd3;--ok:#1f7a45;--warn:#a35a00;--hl:#fff1b8;--hl2:#d9e6ff}
@media (prefers-color-scheme:dark){:root{--bg:#161615;--fg:#ecebe6;--mut:#9d9c95;--line:#33322f;--card:#1f1f1d;--acc:#7da0ff;--ok:#5cc28a;--warn:#e0a44a;--hl:#5a4a10;--hl2:#22355e}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:14px/1.5 system-ui,-apple-system,sans-serif}
header{position:sticky;top:0;z-index:2;background:var(--bg);border-bottom:1px solid var(--line);padding:10px 16px;display:flex;gap:12px;align-items:center;flex-wrap:wrap}
header b{font-size:15px}.grow{flex:1}button,select,input{font:inherit;color:inherit}
button{background:var(--card);border:1px solid var(--line);border-radius:6px;padding:5px 10px;cursor:pointer}
button.primary{background:var(--acc);border-color:var(--acc);color:#fff}button:focus-visible,input:focus-visible,select:focus-visible{outline:2px solid var(--acc);outline-offset:1px}
main{display:grid;grid-template-columns:220px 1fr;min-height:calc(100vh - 52px)}
nav{border-right:1px solid var(--line);overflow:auto;max-height:calc(100vh - 52px);position:sticky;top:52px}
nav a{display:flex;justify-content:space-between;padding:5px 12px;color:inherit;text-decoration:none;border-bottom:1px solid var(--line);font-variant-numeric:tabular-nums}
nav a.cur{background:var(--hl2)}nav a .s{color:var(--mut)}nav a .s.ok{color:var(--ok)}
section{padding:16px;max-width:1100px}.meta{color:var(--mut);margin:0 0 4px}.prompt{font-size:16px;font-weight:600;margin:0 0 12px}
.answer{background:var(--card);border:1px solid var(--line);border-radius:8px;padding:14px;white-space:pre-wrap;max-height:48vh;overflow:auto}
mark{background:var(--hl);color:inherit;border-radius:3px;padding:0 1px}mark sup{font-size:10px;color:var(--acc);font-weight:700;margin-left:1px}
table{width:100%;border-collapse:collapse;margin-top:14px}th,td{border-bottom:1px solid var(--line);padding:4px 6px;text-align:left;vertical-align:middle}
th{color:var(--mut);font-weight:500;font-size:12px}td input[type=text]{width:100%;background:var(--card);border:1px solid var(--line);border-radius:5px;padding:3px 6px}
td.n{width:28px;color:var(--mut);font-variant-numeric:tabular-nums}.bad{border-color:var(--warn)!important}
.row{display:flex;gap:8px;align-items:center;margin-top:12px;flex-wrap:wrap}.hint{color:var(--mut);font-size:12px}
@media (max-width:720px){main{grid-template-columns:1fr}nav{position:static;max-height:30vh}}
</style></head><body>
<header><b>Eval label review</b><span id="prog" class="hint"></span><span class="grow"></span>
<select id="filter" aria-label="Filter"><option value="all">All</option><option value="todo">Not reviewed</option><option value="en">EN</option><option value="de">DE</option><option value="fr">FR</option><option value="es">ES</option></select>
<button id="export" class="primary">Export JSONL</button></header>
<main><nav id="list" aria-label="Answers"></nav><section id="view"></section></main>
<script>
const ORIG = __DATA__;
const KEY = "geomaster-eval-review-v1";
let rows; try { rows = JSON.parse(localStorage.getItem(KEY)) } catch (e) { rows = null }
if (!Array.isArray(rows) || rows.length !== ORIG.length) rows = structuredClone(ORIG);
let cur = 0;
const save = () => { try { localStorage.setItem(KEY, JSON.stringify(rows)) } catch (e) {} };
const esc = s => s.replace(/[&<>"]/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]));
const fold = s => s.normalize("NFC").toLowerCase();
function visible() { const f = document.getElementById("filter").value;
  return rows.map((r, i) => i).filter(i => f === "all" || (f === "todo" ? !rows[i].reviewed : rows[i].locale === f)); }
function highlight(text, brands) {
  const spans = []; const t = fold(text);
  brands.forEach((b, bi) => [b.name, ...b.variants].forEach(form => { const f = fold(form); if (!f) return;
    let i = t.indexOf(f); while (i >= 0) { spans.push([i, i + f.length, bi]); i = t.indexOf(f, i + f.length); } }));
  spans.sort((a, b) => a[0] - b[0] || b[1] - a[1]);
  let out = "", at = 0;
  for (const [s, e, bi] of spans) { if (s < at) continue; out += esc(text.slice(at, s)) + "<mark>" + esc(text.slice(s, e)) + "<sup>" + (bi + 1) + "</sup></mark>"; at = e; }
  return out + esc(text.slice(at));
}
function renderList() {
  const ids = visible(); const done = rows.filter(r => r.reviewed).length;
  document.getElementById("prog").textContent = done + " / " + rows.length + " reviewed";
  document.getElementById("list").innerHTML = ids.map(i => '<a href="#" data-i="' + i + '" class="' + (i === cur ? "cur" : "") + '"><span>' + rows[i].id +
    '</span><span class="s ' + (rows[i].reviewed ? "ok" : "") + '">' + (rows[i].reviewed ? "✓" : rows[i].brands.length) + '</span></a>').join("");
}
function render() {
  const r = rows[cur]; const t = fold(r.answer);
  const missing = f => f && t.indexOf(fold(f)) < 0;
  document.getElementById("view").innerHTML =
    '<p class="meta">' + r.id + " · " + r.locale.toUpperCase() + " · " + (r.country || "") + (r.region ? " · " + esc(r.region) : "") + " · " + r.topic + " · " + esc(r.model) + '</p>' +
    '<p class="prompt">' + esc(r.prompt) + '</p><div class="answer">' + highlight(r.answer, r.brands) + '</div>' +
    '<table><thead><tr><th>#</th><th>Name (as written)</th><th>Other forms in the answer (comma-separated)</th><th>Sentiment</th><th>Recommended</th><th></th></tr></thead><tbody>' +
    r.brands.map((b, i) => '<tr><td class="n">' + (i + 1) + '</td>' +
      '<td><input type="text" data-k="name" data-i="' + i + '" value="' + esc(b.name) + '" class="' + (missing(b.name) ? "bad" : "") + '" aria-label="Name"></td>' +
      '<td><input type="text" data-k="variants" data-i="' + i + '" value="' + esc(b.variants.join(", ")) + '" class="' + (b.variants.some(missing) ? "bad" : "") + '" aria-label="Variants"></td>' +
      '<td><select data-k="sentiment" data-i="' + i + '" aria-label="Sentiment">' + ["positive","neutral","negative"].map(s => '<option' + (s === b.sentiment ? " selected" : "") + '>' + s + '</option>').join("") + '</select></td>' +
      '<td><input type="checkbox" data-k="recommended" data-i="' + i + '"' + (b.recommended ? " checked" : "") + ' aria-label="Recommended"></td>' +
      '<td><button data-up="' + i + '" aria-label="Move up">↑</button> <button data-del="' + i + '" aria-label="Delete">✕</button></td></tr>').join("") +
    '</tbody></table><div class="row"><button id="add">+ Add brand</button><span class="grow"></span>' +
    '<label><input type="checkbox" id="rev"' + (r.reviewed ? " checked" : "") + '> Reviewed</label>' +
    '<button id="next" class="primary">Approve and next (A)</button></div>' +
    '<p class="hint">Order = first appearance in the answer. Orange = text not found in the answer. Keys: A approve and next, J / K next / previous. Edits are saved in this browser until you export.</p>';
  renderList();
}
document.addEventListener("input", e => { const el = e.target, k = el.dataset.k; if (k === undefined) return;
  const b = rows[cur].brands[+el.dataset.i];
  if (k === "variants") b.variants = el.value.split(",").map(s => s.trim()).filter(Boolean);
  else if (k === "recommended") b.recommended = el.checked; else b[k] = el.value;
  save(); if (k === "recommended" || k === "sentiment") return;
  el.classList.toggle("bad", k === "name" ? fold(rows[cur].answer).indexOf(fold(el.value)) < 0 : b.variants.some(v => fold(rows[cur].answer).indexOf(fold(v)) < 0));
});
document.addEventListener("change", e => { if (e.target.id === "rev") { rows[cur].reviewed = e.target.checked; save(); renderList(); }
  if (e.target.id === "filter") renderList(); });
function go(d) { const ids = visible(); const p = ids.indexOf(cur); const n = ids[Math.min(ids.length - 1, Math.max(0, (p < 0 ? 0 : p + d)))]; if (n !== undefined) { cur = n; render(); window.scrollTo(0, 0); } }
function approve() { rows[cur].reviewed = true; rows[cur].brands.forEach((b, i) => b.position = i + 1); save(); go(1); render(); }
document.addEventListener("click", e => { const t = e.target;
  if (t.dataset.i !== undefined && t.closest("nav")) { e.preventDefault(); cur = +t.closest("a").dataset.i; render(); }
  else if (t.closest("nav a")) { e.preventDefault(); cur = +t.closest("a").dataset.i; render(); }
  else if (t.dataset.del !== undefined) { rows[cur].brands.splice(+t.dataset.del, 1); save(); render(); }
  else if (t.dataset.up !== undefined) { const i = +t.dataset.up; if (i > 0) { const b = rows[cur].brands; [b[i - 1], b[i]] = [b[i], b[i - 1]]; save(); render(); } }
  else if (t.id === "add") { rows[cur].brands.push({name: "", variants: [], sentiment: "neutral", recommended: false, position: 0}); save(); render(); }
  else if (t.id === "next") approve();
  else if (t.id === "export") { rows.forEach(r => r.brands.forEach((b, i) => b.position = i + 1));
    const blob = new Blob([rows.map(r => JSON.stringify(r)).join("\n") + "\n"], {type: "application/x-ndjson"});
    const a = document.createElement("a"); a.href = URL.createObjectURL(blob); a.download = "dataset-v1.reviewed.jsonl"; a.click(); }
});
document.addEventListener("keydown", e => { if (/INPUT|SELECT|TEXTAREA/.test(document.activeElement.tagName)) return;
  if (e.key === "a" || e.key === "A") approve(); else if (e.key === "j") go(1); else if (e.key === "k") go(-1); });
render();
</script></body></html>"""

out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(PAGE.replace("__DATA__", data), encoding="utf-8")
print(f"{out} ({len(rows)} answers)")
