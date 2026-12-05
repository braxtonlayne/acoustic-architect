// Generates the Acoustic Architect item textures and a review preview.
//
//   node tools/gen-item-textures.mjs
//
// Each texture is a 16-row ASCII pixel map plus a palette, so the art can be reviewed and edited as text.
// '.' is transparent; every other character must be a key of that texture's palette.
// No npm packages: PNGs are written by hand (IHDR / IDAT / IEND, CRC32, 8-bit RGBA, filter byte 0 per row).
//
// Outputs:
//   src/main/resources/assets/acoustic_architect/textures/item/<name>.png   (16x16)
//   docs/ui/items_preview.png                                               (enlarged review sheet)

import { deflateSync } from 'node:zlib';
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const SIZE = 16;

// ---------------------------------------------------------------------------------------------------------------
// Art. Light comes from the top left; outlines are a dark shade of the material's own hue (lighter on the lit
// side, darker on the shaded side), as on vanilla tools. Colours are taken from the vanilla textures of the
// recipe ingredients so the items sit next to them in the inventory without standing out.
// ---------------------------------------------------------------------------------------------------------------

// Vanilla music disc silhouette: a 14 px black disc, light from the top left, with a 6 px label and a centre hole.
const DISC_BODY = {
  o: '#101014', // outline
  s: '#6a6a7c', // sheen
  h: '#454552', // light
  d: '#26262e', // body
  e: '#17171c', // shade
};
const DISC_ROWS = [
  '................',
  '.....oooooo.....',
  '...oshdddddeo...',
  '..ohddddddddeo..',
  '.ohddddddddddeo.',
  '.ohddlLLmdddddo.',
  '.ohdlLLLLmddeeo.',
  '.ohdlLHHLmddeeo.',
  '.odddLHHLmdeeeo.',
  '.odddLLLLmdeeeo.',
  '.oddddmLmmdeeeo.',
  '.oddddddddeeeeo.',
  '..odddddddeeeo..',
  '...oddddeeeeo...',
  '.....oooooo.....',
  '................',
];

export const TEXTURES = {
  // Stick handle (bottom left) -> note-block-wood head (centre) -> amethyst shard tip (top right).
  tuning_baton: {
    palette: {
      // stick (vanilla stick.png)
      a: '#493615', // lit outline
      b: '#281e0b', // shaded outline
      c: '#896727', // light wood
      d: '#684e1e', // mid wood
      // note block wood (vanilla note_block.png)
      N: '#5a3420', // lit outline
      M: '#292820', // shaded outline
      w: '#b07a55', // highlight
      v: '#945d41', // light
      u: '#7b5039', // mid
      t: '#5a3c29', // shade
      k: '#412818', // sound hole
      // amethyst (vanilla amethyst_shard.png)
      A: '#6f4fab', // lit outline
      D: '#54398a', // shaded outline
      p: '#fecbe6', // glint
      l: '#cfa0f3', // light
      m: '#b38ef3', // mid
      e: '#8d6acc', // shade
    },
    rows: [
      '................',
      '.............AA.',
      '............ApA.',
      '...........AplD.',
      '..........AplmD.',
      '.........AAlmeD.',
      '.......NNNDmeD..',
      '......NwvuMDD...',
      '......NvkuM.....',
      '......NuttM.....',
      '.....aMMMM......',
      '....acb.........',
      '...adb..........',
      '..acb...........',
      '..bb............',
      '................',
    ],
  },

  // Honeycomb-gold tape reel, paper tape showing through the flange windows, loose end of tape trailing off.
  acoustic_reel: {
    palette: {
      // gold flange (vanilla honeycomb.png, outlines from clock_00.png)
      O: '#b26411', // lit outline
      Q: '#752802', // shaded outline
      y: '#fade29', // highlight
      g: '#fabf29', // light
      o: '#ea8e16', // mid
      r: '#d56b2b', // shade
      H: '#3f2e0e', // spindle hole
      // paper tape (vanilla paper.png)
      P: '#fcfcf2', // lit paper
      W: '#d6d6d6', // paper mid
      s: '#aeaeae', // winding line / lit outline
      S: '#878787', // shaded outline
    },
    rows: [
      '................',
      '....OOOOO.......',
      '..OOyyggoOO.....',
      '.OyggPgPgooQ....',
      '.OgPPPgPPWoQ....',
      'OygPPsgsPWorQ...',
      'OgPPsggosWWrQ...',
      'OggggoHoooorQ...',
      'OgPPsoorsWWrQ...',
      'OoPPWsosWWWrQ...',
      '.OoPWWoWWWrQ....',
      '.QorrWoWrrrQ..ss',
      '..QQrrrrrQQsssPS',
      '....QQQQQSPPPWS.',
      '..........SSSS..',
      '................',
    ],
  },

  // Black vinyl disc with a plain silver label: nothing burned onto it yet.
  blank_disc: {
    palette: { ...DISC_BODY, L: '#c4c4cc', l: '#e8e8ee', m: '#8e8e98', H: '#0b0b0f' },
    rows: DISC_ROWS,
  },

  // The same disc with a teal label, as burned by the mod (vanilla discs use other label colours).
  custom_disc: {
    palette: { ...DISC_BODY, L: '#27b9bd', l: '#8ff3ee', m: '#17707c', H: '#0b0b0f' },
    rows: DISC_ROWS,
  },
};

// ---------------------------------------------------------------------------------------------------------------
// Pixel map -> RGBA
// ---------------------------------------------------------------------------------------------------------------

function hexToRgba(hex) {
  const m = /^#([0-9a-f]{6})$/i.exec(hex);
  if (!m) throw new Error(`bad colour ${hex}`);
  const n = parseInt(m[1], 16);
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255, 255];
}

export function rasterize(name, { palette, rows }) {
  if (rows.length !== SIZE) throw new Error(`${name}: expected ${SIZE} rows, got ${rows.length}`);
  const img = { width: SIZE, height: SIZE, data: new Uint8Array(SIZE * SIZE * 4) };
  rows.forEach((row, y) => {
    if (row.length !== SIZE) throw new Error(`${name}: row ${y} is ${row.length} wide: "${row}"`);
    [...row].forEach((ch, x) => {
      if (ch === '.') return;
      if (!(ch in palette)) throw new Error(`${name}: unknown palette key '${ch}' at ${x},${y}`);
      img.data.set(hexToRgba(palette[ch]), (y * SIZE + x) * 4);
    });
  });
  return img;
}

// ---------------------------------------------------------------------------------------------------------------
// PNG writer
// ---------------------------------------------------------------------------------------------------------------

const CRC_TABLE = new Uint32Array(256).map((_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});

function crc32(buf) {
  let c = 0xffffffff;
  for (const byte of buf) c = CRC_TABLE[(c ^ byte) & 255] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const body = Buffer.concat([Buffer.from(type, 'latin1'), data]);
  const out = Buffer.alloc(body.length + 8);
  out.writeUInt32BE(data.length, 0);
  body.copy(out, 4);
  out.writeUInt32BE(crc32(body), body.length + 4);
  return out;
}

export function encodePng({ width, height, data }) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // colour type RGBA
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height); // each row: filter byte 0 + pixels
  for (let y = 0; y < height; y++) {
    Buffer.from(data.buffer, data.byteOffset + y * stride, stride).copy(raw, y * (stride + 1) + 1);
  }
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

// ---------------------------------------------------------------------------------------------------------------
// Preview sheet
// ---------------------------------------------------------------------------------------------------------------

export function canvas(width, height, hex) {
  const img = { width, height, data: new Uint8Array(width * height * 4) };
  fillRect(img, 0, 0, width, height, hex);
  return img;
}

export function fillRect(img, x0, y0, w, h, hex) {
  const rgba = hexToRgba(hex);
  for (let y = Math.max(0, y0); y < Math.min(img.height, y0 + h); y++) {
    for (let x = Math.max(0, x0); x < Math.min(img.width, x0 + w); x++) img.data.set(rgba, (y * img.width + x) * 4);
  }
}

/** Nearest-neighbour blit of `src` at integer `scale`; fully transparent source pixels are skipped. */
export function blit(dst, src, x0, y0, scale) {
  for (let sy = 0; sy < src.height; sy++) {
    for (let sx = 0; sx < src.width; sx++) {
      const i = (sy * src.width + sx) * 4;
      if (src.data[i + 3] === 0) continue;
      const rgba = src.data.subarray(i, i + 4);
      for (let dy = 0; dy < scale; dy++) {
        for (let dx = 0; dx < scale; dx++) {
          dst.data.set(rgba, ((y0 + sy * scale + dy) * dst.width + x0 + sx * scale + dx) * 4);
        }
      }
    }
  }
}

/** A vanilla-style inventory slot: 18x18 units with a dark top/left and a light bottom/right bevel. */
function slot(img, x0, y0, unit, fill, dark, light) {
  fillRect(img, x0, y0, 18 * unit, 18 * unit, fill);
  fillRect(img, x0, y0, 17 * unit, unit, dark);
  fillRect(img, x0, y0, unit, 17 * unit, dark);
  fillRect(img, x0 + unit, y0 + 17 * unit, 17 * unit, unit, light);
  fillRect(img, x0 + 17 * unit, y0 + unit, unit, 17 * unit, light);
}

function buildPreview(items) {
  const big = 16; // x16 enlargement
  const cell = SIZE * big; // 256
  const pad = 24;
  const panelW = pad + items.length * (cell + pad);
  const panelH = cell + 2 * pad;
  const stripH = 18 * 3 + 2 * pad;
  const sheet = canvas(panelW, panelH * 2 + stripH, '#808080');

  // Panel 1: mid grey. Panel 2: dark slot.
  fillRect(sheet, 0, panelH, panelW, panelH, '#1b1b1b');
  items.forEach((item, i) => {
    const x = pad + i * (cell + pad);
    blit(sheet, item, x, pad, big);
    fillRect(sheet, x - 8, panelH + pad - 8, cell + 16, cell + 16, '#101010');
    fillRect(sheet, x, panelH + pad, cell + 8, cell + 8, '#4a4a4a');
    fillRect(sheet, x, panelH + pad, cell, cell, '#2c2c2c');
    blit(sheet, item, x, panelH + pad, big);
  });

  // Strip: real inventory look (panel #c6c6c6, slots #8b8b8b) at GUI scale 3, 2 and 1.
  const stripY = panelH * 2;
  fillRect(sheet, 0, stripY, panelW, stripH, '#c6c6c6');
  let x = pad;
  for (const unit of [3, 2, 1]) {
    for (const item of items) {
      const y = stripY + pad + (18 * 3 - 18 * unit);
      slot(sheet, x, y, unit, '#8b8b8b', '#373737', '#ffffff');
      blit(sheet, item, x + unit, y + unit, unit);
      x += 18 * unit;
    }
    x += pad;
  }
  return sheet;
}

// ---------------------------------------------------------------------------------------------------------------

function write(path, buffer) {
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, buffer);
  console.log(`wrote ${path} (${buffer.length} bytes)`);
}

function main() {
  const textureDir = resolve(ROOT, 'src/main/resources/assets/acoustic_architect/textures/item');
  const images = Object.entries(TEXTURES).map(([name, def]) => {
    const img = rasterize(name, def);
    write(resolve(textureDir, `${name}.png`), encodePng(img));
    return img;
  });
  write(resolve(ROOT, 'docs/ui/items_preview.png'), encodePng(buildPreview(images)));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main();
