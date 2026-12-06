// Renders the raster icons from src/app/icon.svg (the radar mark): favicon.ico, apple-icon.png and
// the web manifest PNGs. Run after changing the mark: `node scripts/generate-icons.mjs`.
import { readFile, writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";

import { chromium } from "@playwright/test";

const root = fileURLToPath(new URL("..", import.meta.url));
const svg = await readFile(`${root}src/app/icon.svg`, "utf8");
const mark = svg.match(/<g[\s\S]*<\/g>/)[0];
const BG = "#06131a";

/** Full-bleed tile with the mark at `scale` of the side (OS masks round the corners; 0.8 keeps it in the maskable safe zone). */
const square = (scale) => {
  const s = 32 * scale;
  const o = (32 - s) / 2;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32"><rect width="32" height="32" fill="${BG}"/><g transform="translate(${o} ${o}) scale(${scale})">${mark}</g></svg>`;
};

const browser = await chromium.launch();
const page = await browser.newPage();
async function png(source, size) {
  await page.setViewportSize({ width: size, height: size });
  await page.setContent(`<style>html,body{margin:0}svg{display:block;width:${size}px;height:${size}px}</style>${source}`);
  return page.locator("svg").screenshot({ omitBackground: true });
}

/** ICO with PNG payloads (supported by every current browser). */
function ico(images) {
  const header = Buffer.alloc(6 + 16 * images.length);
  header.writeUInt16LE(1, 2);
  header.writeUInt16LE(images.length, 4);
  let offset = header.length;
  images.forEach(({ size, data }, i) => {
    const e = 6 + 16 * i;
    header.writeUInt8(size % 256, e);
    header.writeUInt8(size % 256, e + 1);
    header.writeUInt16LE(1, e + 4);
    header.writeUInt16LE(32, e + 6);
    header.writeUInt32LE(data.length, e + 8);
    header.writeUInt32LE(offset, e + 12);
    offset += data.length;
  });
  return Buffer.concat([header, ...images.map((i) => i.data)]);
}

const sizes = [16, 32, 48];
// Sequential: one page, one viewport at a time.
const icoImages = [];
for (const size of sizes) icoImages.push({ size, data: await png(svg, size) });
await writeFile(`${root}src/app/favicon.ico`, ico(icoImages));
await writeFile(`${root}src/app/apple-icon.png`, await png(square(0.72), 180));
await writeFile(`${root}public/icon-192.png`, await png(svg, 192));
await writeFile(`${root}public/icon-512.png`, await png(svg, 512));
await writeFile(`${root}public/icon-maskable-512.png`, await png(square(0.62), 512));
await browser.close();
