// Generates the Acoustic Speaker block textures (16x16, no dependencies; reuses the PNG writer of the item script).
//
//   node tools/gen-block-textures.mjs [previewOut.png]
//
// Outputs src/main/resources/assets/acoustic_architect/textures/block/speaker_{side,front,front_powered}.png.
// The optional argument writes an 8x enlarged review sheet of the three textures side by side.

import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { encodePng } from './gen-item-textures.mjs';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const SIZE = 16;

const rgb = (hex) => [(parseInt(hex.slice(1), 16) >> 16) & 255, (parseInt(hex.slice(1), 16) >> 8) & 255, parseInt(hex.slice(1), 16) & 255];

// Vanilla-like iron/grey tones, lit from the top left.
const METAL = { hi: '#8d9399', mid: '#6c7278', lo: '#52575c', edge: '#3b3f43', rivet: '#a9afb4' };

function newImage() {
  return { width: SIZE, height: SIZE, data: new Uint8Array(SIZE * SIZE * 4) };
}

function put(img, x, y, hex) {
  const [r, g, b] = rgb(hex);
  const i = (y * SIZE + x) * 4;
  img.data[i] = r;
  img.data[i + 1] = g;
  img.data[i + 2] = b;
  img.data[i + 3] = 255;
}

/** Brushed metal plate with a bevelled frame and rivets; shared by every face. */
function plate(img) {
  for (let y = 0; y < SIZE; y++) {
    for (let x = 0; x < SIZE; x++) {
      const grain = (x * 7 + y * 13) % 5 === 0 ? METAL.lo : METAL.mid;
      let c = grain;
      if (x === 0 || y === 0) c = METAL.hi;
      if (x === SIZE - 1 || y === SIZE - 1) c = METAL.edge;
      if (x === 1 && y > 0 && y < SIZE - 1) c = METAL.hi;
      if (y === 1 && x > 0 && x < SIZE - 1) c = METAL.hi;
      if (x === SIZE - 2 && y > 0 && y < SIZE - 1) c = METAL.lo;
      if (y === SIZE - 2 && x > 0 && x < SIZE - 1) c = METAL.lo;
      put(img, x, y, c);
    }
  }
  for (const [x, y] of [[2, 2], [13, 2], [2, 13], [13, 13]]) {
    put(img, x, y, METAL.rivet);
  }
}

function side() {
  const img = newImage();
  plate(img);
  // A seam across the middle so side faces do not read as flat.
  for (let x = 2; x < SIZE - 2; x++) put(img, x, 8, METAL.lo);
  return img;
}

/** Dark grille with a round cone. `lit` swaps the cone to glowing red (redstone powered). */
function front(lit) {
  const img = newImage();
  plate(img);
  const cx = 7.5;
  const cy = 7.5;
  for (let y = 3; y <= 12; y++) {
    for (let x = 3; x <= 12; x++) {
      const d = Math.hypot(x - cx, y - cy);
      if (d > 5.2) continue; // inside a round opening only
      let c;
      if (d > 4.3) c = '#121416'; // dark rim
      else if (d > 2.6) c = ((x + y) % 2 === 0) ? '#26292c' : '#1b1d20'; // woven cone
      else if (d > 1.4) c = '#0f1011'; // dust cap rim
      else c = '#2e3135'; // dust cap
      if (lit) {
        if (d > 4.3) c = '#3a0d0d';
        else if (d > 2.6) c = ((x + y) % 2 === 0) ? '#a82020' : '#8a1818';
        else if (d > 1.4) c = '#d8402e';
        else c = '#ff7a4d';
      }
      put(img, x, y, c);
    }
  }
  return img;
}

function enlarge(images, scale) {
  const w = images.length * (SIZE + 1) * scale;
  const h = SIZE * scale;
  const sheet = { width: w, height: h, data: new Uint8Array(w * h * 4) };
  images.forEach((img, n) => {
    for (let y = 0; y < SIZE; y++) {
      for (let x = 0; x < SIZE; x++) {
        for (let dy = 0; dy < scale; dy++) {
          for (let dx = 0; dx < scale; dx++) {
            const o = ((y * scale + dy) * w + (n * (SIZE + 1) + x) * scale + dx) * 4;
            const s = (y * SIZE + x) * 4;
            sheet.data.set(img.data.subarray(s, s + 4), o);
          }
        }
      }
    }
  });
  return sheet;
}

function write(path, buffer) {
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, buffer);
  console.log(`wrote ${path} (${buffer.length} bytes)`);
}

function main() {
  const dir = resolve(ROOT, 'src/main/resources/assets/acoustic_architect/textures/block');
  const all = { speaker_side: side(), speaker_front: front(false), speaker_front_powered: front(true) };
  for (const [name, img] of Object.entries(all)) write(resolve(dir, `${name}.png`), encodePng(img));
  if (process.argv[2]) write(resolve(process.argv[2]), encodePng(enlarge(Object.values(all), 8)));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main();
