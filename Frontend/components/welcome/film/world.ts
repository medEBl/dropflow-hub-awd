import { clamp, ease, mix } from "./timeline";

/**
 * Le décor du film : un seul monde, de gauche à droite, posé sur la ligne de flux (y = 0).
 * Tout se calcule depuis `t`, donc le film se rejoue à l'envers. `clock` (secondes) anime seulement les détails vivants.
 */
export type Mode = "dark" | "light";
type Ctx = CanvasRenderingContext2D;

const PALETTE = {
  dark: {
    sky: "#0b1020", horizon: "#18224a", hush: "#04060d", far: "#121a35", mid: "#19234a", near: "#222e5c", ink: "#0a0e1d",
    item: "#2a3768", item2: "#35447c", wall: "#1c2650", trim: "#46558f", window: "#0e1530", lit: "#ffd9a0", pale: "#c5d0f2",
    line: "rgba(160,180,255,0.3)", ground: "#090d1a", shadow: "rgba(0,0,0,0.45)", green: "#34d399", glow: 1,
  },
  light: {
    sky: "#f3f5fb", horizon: "#dbe4f8", hush: "#ffffff", far: "#dde4f3", mid: "#cad4ea", near: "#b4c1df", ink: "#7d8cb3",
    item: "#b9c5e2", item2: "#a3b2d6", wall: "#d3dcf0", trim: "#8d9cc4", window: "#eef2fb", lit: "#ffc65c", pale: "#53618b",
    line: "rgba(50,66,120,0.32)", ground: "#e4e9f5", shadow: "rgba(40,54,100,0.2)", green: "#0c8a5a", glow: 0.6,
  },
};
type Palette = (typeof PALETTE)["dark"];

/* ───────── Lieux ───────── */
const SHELF = { x: 1400, y: -230 };
const SHOP = 2700;
const PACK = 3010;
const CALL = 4100;
const HOUSE = 8320;
const step = 170;

const hash = (n: number) => {
  const s = Math.sin(n * 127.1 + 11.7) * 43758.5453;
  return s - Math.floor(s);
};
/** La ligne de flux ondule au départ, puis devient le sol. */
const flow = (x: number) => 24 * Math.sin(x / 150) * (1 - ease(x, 500, 1000));

/* ───────── Caméra : chaque scène place son sujet dans une zone libre de l'écran ───────── */
interface Shot { x: number; y: number; w: number; h: number; area: [x0: number, y0: number, x1: number, y1: number] }
const truckAt = (t: number) => (t < 3.52 ? mix(3000, CALL + 44, ease(t, 3.32, 3.5)) : mix(CALL + 44, HOUSE - 370, ease(t, 3.54, 4.8)));

function shots(t: number, narrow: boolean): Shot[] {
  const truck = Math.max(truckAt(t), CALL);
  return narrow
    ? [
        { x: 10, y: -58, w: 250, h: 220, area: [0.05, 0.68, 0.95, 0.96] },
        { x: SHELF.x, y: -235, w: 400, h: 440, area: [0.02, 0.43, 0.98, 0.88] },
        { x: 2745, y: -190, w: 600, h: 430, area: [0.02, 0.14, 0.98, 0.56] },
        { x: CALL, y: -110, w: 470, h: 330, area: [0.04, 0.42, 0.96, 0.82] },
        { x: truck + 30, y: -110, w: 340, h: 300, area: [0.02, 0.44, 0.98, 0.84] },
        { x: 8440, y: -170, w: 510, h: 400, area: [0.02, 0.4, 0.98, 0.84] },
      ]
    : [
        { x: 10, y: -62, w: 250, h: 230, area: [0.54, 0.2, 0.98, 0.88] },
        { x: SHELF.x, y: -225, w: 560, h: 470, area: [0.03, 0.14, 0.58, 0.9] },
        { x: 2755, y: -190, w: 620, h: 420, area: [0.44, 0.14, 0.98, 0.86] },
        { x: CALL, y: -105, w: 800, h: 310, area: [0.14, 0.46, 0.86, 0.86] },
        { x: truck, y: -90, w: 520, h: 260, area: [0.3, 0.44, 0.94, 0.88] },
        { x: 8540, y: -190, w: 860, h: 420, area: [0.06, 0.2, 0.92, 0.88] },
      ];
}

export interface View { width: number; height: number; x: number; y: number; zoom: number; cx: number; cy: number; narrow: boolean }
export function camera(t: number, width: number, height: number): View {
  const narrow = width < 760 || width / height < 0.95;
  const all = shots(t, narrow);
  const frame = (s: Shot) => {
    const [x0, y0, x1, y1] = s.area;
    return { x: s.x, y: s.y, zoom: Math.min(((x1 - x0) * width) / s.w, ((y1 - y0) * height) / s.h), cx: ((x0 + x1) / 2) * width, cy: ((y0 + y1) / 2) * height };
  };
  const i = clamp(Math.floor(t), 0, all.length - 1);
  const a = frame(all[i]);
  const b = frame(all[Math.min(i + 1, all.length - 1)]);
  // La caméra attend la fin de chaque lecture ; après le « oui », elle attend aussi le départ du camion
  const k = ease(t - i, i === 3 ? 0.44 : 0.16, 0.86);
  return { width, height, narrow, x: mix(a.x, b.x, k), y: mix(a.y, b.y, k), zoom: Math.exp(mix(Math.log(a.zoom), Math.log(b.zoom), k)), cx: mix(a.cx, b.cx, k), cy: mix(a.cy, b.cy, k) };
}
export const project = (v: View, x: number, y: number) => ({ x: v.cx + (x - v.x) * v.zoom, y: v.cy + (y - v.y) * v.zoom });
export const walletX = (narrow: boolean) => (narrow ? 8580 : 8850);

/* ───────── Les deux acteurs : le colis et la lampe qu'il contient ───────── */
function parcelAt(t: number) {
  if (t < 1.5) {
    const x = SHELF.x * ease(t, 0.14, 0.76);
    const up = ease(t, 0.52, 0.78);
    return { x, y: mix(flow(x), SHELF.y, up) - 60 * Math.sin(Math.PI * up), s: mix(1.12, 0.62, ease(t, 0.2, 0.7)), open: ease(t, 0.8, 0.9), a: 1 - ease(t, 0.9, 1) };
  }
  if (t < 3.3) return { x: mix(PACK, CALL, ease(t, 2.54, 2.86)), y: 0, s: mix(0.72, 0.85, ease(t, 2.5, 2.8)), open: 1 - ease(t, 2.44, 2.52), a: ease(t, 2.1, 2.2) };
  if (t < 4.7) {
    const lift = ease(t, 3.34, 3.44) * 130 - ease(t, 3.5, 3.56) * 84;
    return { x: t < 3.52 ? CALL : truckAt(t) - 44, y: -lift, s: 0.85, open: 0, a: 1 };
  }
  const hop = ease(t, 4.76, 4.9);
  return { x: mix(truckAt(t) - 44, HOUSE - 62, hop), y: mix(-46, 0, hop) - 90 * Math.sin(Math.PI * hop), s: mix(0.85, 0.7, hop), open: 0, a: 1 };
}
export function lampAt(t: number) {
  const go = ease(t, 1.22, 1.8);
  const pack = ease(t, 2.24, 2.42);
  const x = mix(mix(SHELF.x, SHOP - 40, go), PACK, pack);
  const y = mix(mix(SHELF.y + 8 * ease(t, 0.96, 1.1), -84, go), -8, pack) - 110 * Math.sin(Math.PI * go) - 170 * Math.sin(Math.PI * pack);
  return { x, y, s: mix(mix(0.5, 1.02, ease(t, 0.92, 1.1)), 0.4, pack), a: ease(t, 0.86, 0.94) * (1 - ease(t, 2.42, 2.47)), on: ease(t, 0.98, 1.06) * (1 - ease(t, 2.22, 2.3)) };
}

/* ───────── Petits outils de dessin ───────── */
function box(c: Ctx, x: number, y: number, w: number, h: number, r = 0) {
  c.beginPath();
  if (r) c.roundRect(x, y, w, h, r);
  else c.rect(x, y, w, h);
  c.fill();
}
function poly(c: Ctx, points: number[][]) {
  c.beginPath();
  points.forEach(([x, y], i) => (i ? c.lineTo(x, y) : c.moveTo(x, y)));
  c.closePath();
  c.fill();
}
function halo(c: Ctx, x: number, y: number, r: number, rgb: string, a: number) {
  if (a <= 0.004) return;
  const g = c.createRadialGradient(x, y, 0, x, y, r);
  g.addColorStop(0, `rgba(${rgb},${a})`);
  g.addColorStop(0.45, `rgba(${rgb},${a * 0.32})`);
  g.addColorStop(1, `rgba(${rgb},0)`);
  c.fillStyle = g;
  c.fillRect(x - r, y - r, r * 2, r * 2);
}
const ORANGE = "255,122,47";
const WARM = "255,205,130";

function drawParcel(c: Ctx, p: Palette, x: number, y: number, s: number, open: number, a: number, glow: number) {
  if (a <= 0) return;
  halo(c, x, y - 45 * s, 230 * s, ORANGE, glow * p.glow * a);
  c.save();
  c.globalAlpha = a;
  c.translate(x, y);
  c.fillStyle = p.shadow;
  c.beginPath();
  c.ellipse(8 * s, 1, 74 * s, 9 * s, 0, 0, 7);
  c.fill();
  c.scale(s, s);
  // Côté, dessus, face : la lumière vient d'en haut à gauche
  c.fillStyle = "#b63f16";
  poly(c, [[42, 0], [68, -20], [68, -104], [42, -86]]);
  if (open > 0.02) {
    c.fillStyle = "#5e1f0a";
    poly(c, [[-56, -86], [42, -86], [68, -104], [-30, -104]]);
    c.fillStyle = "#ffa565";
    poly(c, [[-30, -104], [68, -104], [68 + 8 * open, -104 - 34 * open], [-30 + 8 * open, -104 - 34 * open]]);
    c.fillStyle = "#e0672c";
    poly(c, [[-56, -86], [-30, -104], [-30 - 36 * open, -104 - 16 * open], [-56 - 36 * open, -86 - 16 * open]]);
  } else {
    c.fillStyle = "#ffb27a";
    poly(c, [[-56, -86], [42, -86], [68, -104], [-30, -104]]);
    c.fillStyle = "#ffe0c4";
    poly(c, [[-16, -86], [2, -86], [28, -104], [10, -104]]);
  }
  const g = c.createLinearGradient(-56, -86, 30, 0);
  g.addColorStop(0, "#ff9a50");
  g.addColorStop(1, "#f2602c");
  c.fillStyle = g;
  box(c, -56, -86, 98, 86, 2);
  c.fillStyle = "#ffe0c4";
  box(c, -16, -86, 18, 26);
  // La goutte et la ligne du logo, imprimées sur le carton
  c.save();
  c.translate(-48, -49);
  c.scale(1.35, 1.35);
  c.fillStyle = c.strokeStyle = "#5e1f0a";
  c.fill(DROP);
  c.lineWidth = 2.3;
  c.lineCap = "round";
  c.stroke(WAVE);
  c.restore();
  c.restore();
}
// Créés au premier dessin : Path2D n'existe pas pendant le rendu serveur
let DROP: Path2D;
let WAVE: Path2D;

function drawLamp(c: Ctx, p: Palette, x: number, y: number, s: number, a: number, on: number) {
  if (a <= 0) return;
  c.save();
  c.globalAlpha = a;
  c.translate(x, y);
  c.scale(s, s);
  if (on > 0) {
    halo(c, 34, -78, 190, WARM, 0.5 * on * p.glow);
    const g = c.createLinearGradient(0, -92, 0, 0);
    g.addColorStop(0, `rgba(255,214,140,${0.75 * on})`);
    g.addColorStop(1, "rgba(255,214,140,0.04)");
    c.fillStyle = g;
    poly(c, [[14, -92], [58, -92], [96, 0], [-14, 0]]);
  }
  c.lineCap = c.lineJoin = "round";
  c.strokeStyle = p.pale;
  c.lineWidth = 6;
  c.beginPath();
  c.moveTo(-34, -6);
  c.lineTo(-46, -76);
  c.lineTo(22, -126);
  c.stroke();
  c.fillStyle = p.pale;
  box(c, -66, -9, 64, 9, 4);
  c.beginPath();
  c.arc(-46, -76, 6, 0, 7);
  c.fill();
  c.fillStyle = "#ff7a2f";
  poly(c, [[22, -138], [48, -132], [64, -90], [8, -90]]);
  c.fillStyle = on > 0.1 ? p.lit : p.item2;
  c.beginPath();
  c.ellipse(36, -90, 27, 5, 0, 0, 7);
  c.fill();
  c.restore();
}

/* ───────── Décors ───────── */
function drawRack(c: Ctx, p: Palette, from: number, to: number, seed: number, rows: number, tint: [string, string], gap: boolean) {
  for (let r = 0; r < rows; r++) {
    const y = SHELF.y + (1 - r) * step;
    for (let i = Math.ceil(from / 118); i * 118 < to; i++) {
      const x = i * 118;
      if (gap && r === 1 && Math.abs(x - SHELF.x) < 100) continue;
      const k = hash(i * 7 + r * 31 + seed);
      c.fillStyle = tint[k > 0.5 ? 1 : 0];
      const h = 50 + 62 * hash(i * 3 + r * 17 + seed);
      if (k < 0.45) {
        box(c, x - 42, y - h, 84, h, 3);
        c.fillStyle = tint[1];
        box(c, x - 7, y - h, 14, h * 0.3);
      } else if (k < 0.66) {
        box(c, x - 44, y - 46, 88, 46, 3);
        box(c, x - 34, y - 90, 66, 42, 3);
      } else if (k < 0.84) {
        // Flacons
        for (const d of [-30, 0, 30]) {
          box(c, x + d - 11, y - 62, 22, 62, 7);
          box(c, x + d - 5, y - 76, 10, 16, 2);
        }
      } else {
        c.beginPath();
        c.ellipse(x, y - 38, 36, 38, 0, 0, 7);
        c.fill();
        box(c, x - 14, y - 92, 28, 26, 4);
      }
    }
    c.fillStyle = p.trim;
    box(c, from - 40, y, to - from + 80, 9);
  }
}

function drawShop(c: Ctx, p: Palette) {
  c.fillStyle = p.wall;
  box(c, SHOP - 240, -390, 470, 390, 6);
  c.fillStyle = p.near;
  box(c, SHOP - 252, -404, 494, 20, 4);
  // Vitrine
  c.fillStyle = p.window;
  box(c, SHOP - 206, -286, 282, 226, 4);
  halo(c, SHOP - 40, -160, 190, WARM, 0.24 * p.glow);
  c.fillStyle = p.trim;
  box(c, SHOP - 216, -62, 302, 12, 2);
  c.fillStyle = p.item;
  box(c, SHOP - 118, -84, 156, 23, 3);
  // Porte
  c.fillStyle = p.window;
  box(c, SHOP + 112, -236, 88, 236, 4);
  c.fillStyle = p.trim;
  box(c, SHOP + 122, -120, 5, 34, 2);
  // Store à rayures
  for (let i = 0; i < 12; i++) {
    const x = SHOP - 226 + i * 37.5;
    c.fillStyle = i % 2 ? p.pale : p.item2;
    c.beginPath();
    c.moveTo(x + 6, -346);
    c.lineTo(x + 38, -346);
    c.lineTo(x + 37.5, -296);
    c.arc(x + 18.75, -296, 18.75, 0, Math.PI);
    c.fill();
  }
}

function drawCall(c: Ctx, p: Palette, t: number, clock: number, narrow: boolean) {
  const a = ease(t, 2.62, 2.84) * (1 - ease(t, 3.4, 3.56));
  if (a <= 0) return;
  const reach = narrow ? 180 : 330;
  const y = -190;
  const yes = ease(t, 3.1, 3.24);
  c.save();
  c.globalAlpha = a;
  c.translate(CALL, y);
  c.lineCap = c.lineJoin = "round";
  const head = yes > 0.95 ? p.green : p.pale;
  // Le casque de l'agent
  c.strokeStyle = head;
  c.fillStyle = head;
  c.lineWidth = 7;
  c.beginPath();
  c.arc(-reach, 0, 34, Math.PI, 0);
  c.moveTo(-reach + 34, 18);
  c.quadraticCurveTo(-reach + 32, 46, -reach + 6, 46);
  c.stroke();
  box(c, -reach - 42, -4, 17, 34, 7);
  box(c, -reach + 25, -4, 17, 34, 7);
  // Le téléphone de la cliente
  halo(c, reach, 0, 130, "52,211,153", 0.45 * yes * p.glow);
  c.fillStyle = p.item2;
  box(c, reach - 27, -50, 54, 100, 11);
  c.fillStyle = yes > 0.05 ? p.green : p.window;
  box(c, reach - 21, -40, 42, 78, 4);
  // La voix : l'agent parle, puis la réponse arrive depuis le téléphone
  const x0 = -reach + 58;
  const x1 = reach - 44;
  const talk = ease(t, 2.84, 2.92) * (1 - ease(t, 3.05, 3.12));
  const answer = ease(t, 3.1, 3.16) * (1 - ease(t, 3.24, 3.38));
  const wave = () => {
    c.beginPath();
    for (let x = x0; x <= x1; x += 4) {
      const k = (x - x0) / (x1 - x0);
      const edge = Math.sin(Math.PI * k);
      const voice = Math.sin(x * 0.19 - clock * 7) * 0.6 + Math.sin(x * 0.083 + clock * 4.3) * 0.7;
      const syllable = 0.45 + 0.55 * Math.sin(k * 15 - clock * 3);
      const reply = Math.exp(-(((k - mix(1, 0.35, yes)) / 0.22) ** 2));
      c.lineTo(x, edge * voice * (34 * talk * syllable + 58 * answer * reply));
    }
    c.stroke();
  };
  c.lineWidth = 4;
  c.strokeStyle = p.pale;
  wave();
  if (yes > 0) {
    c.beginPath();
    c.rect(mix(x1, x0 - 10, yes), -90, x1 - x0 + 40, 180);
    c.clip();
    c.lineWidth = 5.5;
    c.strokeStyle = p.green;
    wave();
  }
  c.restore();
}

function drawTruck(c: Ctx, p: Palette, x: number, a: number) {
  if (a <= 0) return;
  c.save();
  c.globalAlpha = a;
  c.translate(x, 0);
  c.fillStyle = p.shadow;
  c.beginPath();
  c.ellipse(10, 1, 145, 9, 0, 0, 7);
  c.fill();
  // Phares
  const g = c.createLinearGradient(118, 0, 400, 0);
  g.addColorStop(0, `rgba(${WARM},${0.55 * p.glow})`);
  g.addColorStop(1, `rgba(${WARM},0)`);
  c.fillStyle = g;
  poly(c, [[116, -46], [400, -84], [400, 0], [116, -28]]);
  c.fillStyle = p.item2;
  box(c, -124, -46, 172, 16, 3);
  box(c, -124, -74, 8, 34, 2);
  c.beginPath();
  c.moveTo(46, -24);
  c.lineTo(46, -112);
  c.quadraticCurveTo(46, -120, 54, -120);
  c.lineTo(82, -120);
  c.quadraticCurveTo(92, -120, 97, -110);
  c.lineTo(110, -76);
  c.quadraticCurveTo(122, -72, 122, -60);
  c.lineTo(122, -24);
  c.closePath();
  c.fillStyle = p.pale;
  c.fill();
  c.fillStyle = p.window;
  poly(c, [[62, -108], [82, -108], [95, -76], [62, -76]]);
  c.fillStyle = p.lit;
  box(c, 112, -50, 10, 14, 3);
  for (const wheel of [-82, 84]) {
    c.fillStyle = p.ink;
    c.beginPath();
    c.arc(wheel, -19, 21, 0, 7);
    c.fill();
    c.fillStyle = p.trim;
    c.beginPath();
    c.arc(wheel, -19, 9, 0, 7);
    c.fill();
    c.strokeStyle = p.pale;
    c.lineWidth = 3;
    c.beginPath();
    c.moveTo(wheel - 12 * Math.cos(x / 21), -19 - 12 * Math.sin(x / 21));
    c.lineTo(wheel + 12 * Math.cos(x / 21), -19 + 12 * Math.sin(x / 21));
    c.stroke();
  }
  c.restore();
}

function drawHouse(c: Ctx, p: Palette, t: number) {
  const open = ease(t, 4.84, 4.96);
  const home = ease(t, 5, 5.08);
  c.fillStyle = p.wall;
  box(c, HOUSE - 130, -330, 250, 330, 4);
  c.fillStyle = p.near;
  box(c, HOUSE - 144, -346, 278, 20, 4);
  // Fenêtre : la lampe s'y allume une fois livrée
  c.fillStyle = home > 0.5 ? p.lit : p.window;
  box(c, HOUSE - 98, -292, 92, 88, 4);
  if (home > 0) {
    halo(c, HOUSE - 52, -248, 150, WARM, 0.6 * home * p.glow);
    c.save();
    c.globalAlpha *= home;
    c.fillStyle = p.lit;
    box(c, HOUSE - 98, -292, 92, 88, 4);
    c.restore();
    drawLamp(c, { ...p, pale: "#53618b" }, HOUSE - 50, -205, 0.5, home, 0);
  }
  c.fillStyle = p.trim;
  box(c, HOUSE - 104, -204, 104, 8, 2);
  // Porte et lumière du couloir
  const dx = HOUSE + 12;
  c.fillStyle = p.lit;
  box(c, dx, -172, 82, 172, 3);
  if (open > 0) {
    c.fillStyle = `rgba(${WARM},${0.34 * open * p.glow})`;
    poly(c, [[dx, 0], [dx + 82, 0], [dx + 130, 34], [dx - 80, 34]]);
  }
  c.fillStyle = p.near;
  poly(c, [[dx + 82, -172], [dx + 82, 0], [mix(dx, dx + 106, open), 12 * open], [mix(dx, dx + 106, open), -172 - 10 * open]]);
}

function drawWallet(c: Ctx, p: Palette, t: number, narrow: boolean) {
  const a = ease(t, 4.7, 4.86);
  if (a <= 0) return;
  const x = walletX(narrow);
  const s = narrow ? 0.72 : 1;
  const full = ease(t, 4.98, 5.12);
  halo(c, x, -60 * s, 210 * s, "52,211,153", 0.38 * full * p.glow);
  c.save();
  c.globalAlpha = a;
  c.translate(x, 0);
  c.scale(s, s);
  c.fillStyle = p.shadow;
  c.beginPath();
  c.ellipse(0, 1, 104, 9, 0, 0, 7);
  c.fill();
  // Les billets montent quand le paiement arrive
  for (let i = 0; i < 3; i++) {
    c.save();
    c.translate(-34 + i * 30, -96 - 58 * ease(t, 4.99 + i * 0.03, 5.07 + i * 0.03));
    c.rotate(-0.12 + i * 0.12);
    c.fillStyle = p.green;
    box(c, -44, 0, 88, 60, 5);
    c.fillStyle = p.shadow;
    box(c, -34, 9, 68, 3);
    c.restore();
  }
  c.fillStyle = p.item;
  box(c, -92, -112, 184, 112, 16);
  c.fillStyle = p.item2;
  box(c, -92, -92, 184, 92, 16);
  c.fillStyle = p.trim;
  box(c, 34, -66, 66, 38, 12);
  c.fillStyle = full > 0.5 ? p.green : p.window;
  c.beginPath();
  c.arc(56, -47, 8, 0, 7);
  c.fill();
  c.restore();
}

/** Une rangée d'immeubles ; `depth` règle la distance, donc la vitesse. */
function drawCity(c: Ctx, p: Palette, v: View, depth: number, base: number, tall: number, tone: string, seed: number, lights: boolean) {
  const wide = 130;
  const half = v.width / v.zoom;
  const mid = v.x * depth;
  for (let i = Math.floor((mid - half) / wide); i * wide < mid + half; i++) {
    const x = i * wide;
    const far = x / depth;
    if (far < 4350 || far > 9900) continue;
    const h = tall * (0.45 + 0.75 * hash(i + seed));
    c.fillStyle = tone;
    box(c, x, base - h, wide - 10 * hash(i * 3 + seed), h + 40);
    if (hash(i * 5 + seed) > 0.62) box(c, x + 24, base - h - 26, 8, 28);
    if (!lights) continue;
    for (let r = 0; r * 38 < h - 50; r++)
      for (let k = 0; k < 3; k++) {
        const on = hash(i * 13 + r * 5 + k * 3 + seed);
        if (on < 0.55) continue;
        c.fillStyle = on > 0.86 ? p.lit : p.near;
        box(c, x + 18 + k * 34, base - h + 22 + r * 38, 14, 18);
      }
  }
}

/* ───────── Une image du film ───────── */
export interface Frame { t: number; clock: number; intro: number; mode: Mode; view: View; dpr: number }
export function draw(c: Ctx, { t, clock, intro, mode, view: v, dpr }: Frame) {
  DROP ??= new Path2D("M12 2.6c3.1 3.7 4.7 6.2 4.7 8.4a4.7 4.7 0 0 1-9.4 0c0-2.2 1.6-4.7 4.7-8.4Z");
  WAVE ??= new Path2D("M2.5 18.6c2.4-2.2 4.4-2.2 6.4-.3s4.2 1.9 6.2 0 4-1.9 6.4.3");
  const p = PALETTE[mode];
  const layer = (depth: number) => c.setTransform(v.zoom * dpr, 0, 0, v.zoom * dpr, (v.cx - v.x * depth * v.zoom) * dpr, (v.cy - v.y * v.zoom) * dpr);
  const group = (alpha: number, paint: () => void) => {
    if (alpha <= 0.003) return;
    c.save();
    c.globalAlpha = alpha;
    paint();
    c.restore();
  };

  // Ciel, puis le silence de l'appel
  c.setTransform(dpr, 0, 0, dpr, 0, 0);
  c.globalAlpha = 1;
  const floor = clamp(project(v, 0, 0).y, 1, v.height);
  const sky = c.createLinearGradient(0, 0, 0, floor);
  sky.addColorStop(0.15, p.sky);
  sky.addColorStop(1, p.horizon);
  c.fillStyle = sky;
  c.fillRect(0, 0, v.width, v.height);
  const hush = ease(t, 2.6, 2.86) * (1 - ease(t, 3.36, 3.62));

  const city = ease(t, 3.42, 3.7);
  if (city > 0) {
    layer(0.25);
    group(city, () => drawCity(c, p, v, 0.25, 0, 330, p.far, 3, false));
    layer(0.5);
    group(city, () => drawCity(c, p, v, 0.5, 0, 230, p.mid, 40, true));
  }

  const lamp = lampAt(t);
  const rack = ease(t, 0.3, 0.7) * (1 - ease(t, 1.35, 1.75));
  if (rack > 0) {
    layer(0.62);
    c.translate(SHELF.x * 0.62, -40);
    c.scale(0.72, 0.72);
    c.translate(-SHELF.x, 0);
    group(rack * 0.75, () => drawRack(c, p, 560, v.narrow ? 2240 : 1640, 90, v.narrow ? 3 : 4, [p.far, p.mid], false));
    layer(1);
    group(rack, () => {
      drawRack(c, p, 1010, v.narrow ? 1800 : 1600, 5, 3, [p.item, p.near], true);
      c.fillStyle = p.trim;
      for (const x of v.narrow ? [972, 1282, 1518, 1828] : [972, 1282, 1518, 1640]) box(c, x - 5, -470, 10, 470);
    });
  }
  layer(1);
  group(ease(t, 1.3, 1.65) * (1 - ease(t, 2.58, 2.85)), () => drawShop(c, p));
  group(ease(t, 4.3, 4.6), () => drawHouse(c, p, t));

  // Sol, sous la ligne
  c.setTransform(dpr, 0, 0, dpr, 0, 0);
  const land = ease(t, 0.35, 0.8);
  if (land > 0 && floor < v.height) {
    const g = c.createLinearGradient(0, floor, 0, v.height);
    g.addColorStop(0, p.ground);
    g.addColorStop(1, p.sky);
    group(land, () => {
      c.fillStyle = g;
      c.fillRect(0, floor, v.width, v.height - floor);
    });
  }
  group(hush * 0.94, () => {
    c.fillStyle = p.hush;
    c.fillRect(0, 0, v.width, v.height);
  });

  // La ligne de flux : grise devant, allumée derrière le colis
  layer(1);
  const parcel = parcelAt(t);
  const half = v.width / v.zoom;
  const left = v.x - half;
  const right = v.x + half;
  const head = t < 0.14 ? 0 : t < 1.5 ? parcel.x : t < 2.2 ? lamp.x : parcel.x;
  const ripple = intro < 1 && intro > 0.42 ? Math.sin((intro - 0.42) * 30) * 20 * (1 - ease(intro, 0.42, 1)) : 0;
  // Sur grand écran, la ligne naît à côté du titre et ne passe pas derrière lui
  const born = v.narrow ? left : mix(-150, left, ease(t, 0.1, 0.5));
  const trace = (from: number, to: number, shift: number) => {
    c.beginPath();
    for (let x = from; x <= to + 8; x += 8) {
      const px = Math.min(x, to);
      c.lineTo(px, flow(px) + ripple * Math.exp(-((px / 170) ** 2)) + shift * (34 + 14 * Math.sin(px / 210 + clock * 0.5)) * (1 - ease(px, 300, 900)));
    }
    c.stroke();
  };
  c.lineWidth = 3;
  for (const [shift, alpha] of [[2, 0.25], [1, 0.5], [0, 1]]) {
    if (shift && t > 0.9) continue;
    c.globalAlpha = alpha;
    c.strokeStyle = p.line;
    trace(Math.max(left, born), right, shift);
    if (head > left) {
      const g = c.createLinearGradient(Math.max(left, born, head - 900), 0, head, 0);
      g.addColorStop(0, `rgba(${ORANGE},0)`);
      g.addColorStop(1, `rgba(${ORANGE},${t < 3 ? 1 : mix(0.25, 1, city)})`);
      c.strokeStyle = g;
      trace(Math.max(left, born), Math.min(right, head), shift);
    }
  }
  c.globalAlpha = 1;

  // Lampadaires : ils s'allument au passage du camion
  const truck = truckAt(t);
  if (city > 0)
    group(city, () => {
      for (let x = 4460; x < 8100; x += 300) {
        if (x < left - 100 || x > right + 100) continue;
        const on = ease(truck, x - 150, x + 10);
        c.fillStyle = p.trim;
        box(c, x - 3, -212, 6, 212);
        box(c, x - 3, -216, 52, 6, 3);
        if (on > 0) {
          c.fillStyle = `rgba(${WARM},${0.2 * on * p.glow})`;
          poly(c, [[x + 28, -206], [x + 54, -206], [x + 130, 0], [x - 48, 0]]);
          halo(c, x + 41, -206, 56, WARM, 0.8 * on * p.glow);
        }
        c.fillStyle = on > 0.3 ? p.lit : p.item;
        box(c, x + 26, -212, 30, 8, 4);
      }
    });

  drawCall(c, p, t, clock, v.narrow);
  drawWallet(c, p, t, v.narrow);
  drawTruck(c, p, truck, ease(t, 3.32, 3.4));

  // Ouverture : la goutte du logo tombe et devient le colis
  const yes = ease(t, 3.14, 3.26);
  const rest = hush * (1 - yes);
  const glow = 0.5 * (1 - rest * 0.75);
  if (intro < 0.46 && t < 0.5) {
    const y = mix(-760, 0, (intro / 0.44) ** 2);
    c.save();
    c.translate(-60, Math.min(y, 0) - 84);
    c.scale(5, 5);
    c.fillStyle = "#ff7a2f";
    c.fill(DROP);
    c.restore();
  } else {
    const k = clamp((intro - 0.44) / 0.4);
    const pop = t < 0.5 ? 1 + 2.1 * (k - 1) ** 3 + 1.1 * (k - 1) ** 2 : 1;
    const bob = t < 0.5 ? Math.sin(clock * 1.4) * 3 * (1 - ease(t, 0.1, 0.3)) : 0;
    drawParcel(c, p, parcel.x, parcel.y + bob + ripple * 0.5, parcel.s * Math.max(pop, 0.01), parcel.open, parcel.a, glow);
    if (rest > 0) {
      // En attente du « oui », le colis reste dans l'ombre
      group(rest * 0.45 * parcel.a, () => {
        c.fillStyle = p.hush;
        c.translate(parcel.x, 0);
        c.scale(parcel.s, parcel.s);
        poly(c, [[-57, 1], [42, 1], [69, -19], [69, -105], [-30, -105], [-57, -87]]);
      });
    }
  }
  c.save();
  if (t > 2.2) {
    // Dans le carton, la lampe disparaît derrière le bord
    c.beginPath();
    c.rect(left, -2000, right - left, 2000 - 86 * parcel.s);
    c.clip();
  }
  drawLamp(c, p, lamp.x, lamp.y, lamp.s, lamp.a, lamp.on);
  c.restore();

  // Le paiement remonte la ligne jusqu'au portefeuille
  const pay = ease(t, 4.94, 5.06);
  if (pay > 0) {
    const from = HOUSE + 53;
    const to = walletX(v.narrow) - (v.narrow ? 60 : 88);
    c.strokeStyle = p.green;
    c.lineWidth = 5;
    c.beginPath();
    c.moveTo(from, 0);
    c.lineTo(mix(from, to, pay), 0);
    c.stroke();
    for (let i = 0; i < 4; i++) {
      const k = clamp(ease(t, 4.94 + i * 0.02, 5.05 + i * 0.02));
      if (k <= 0 || k >= 1) continue;
      halo(c, mix(from, to, k), -10, 34, "52,211,153", 0.7 * p.glow);
      c.fillStyle = p.green;
      c.beginPath();
      c.arc(mix(from, to, k), -11, 9, 0, 7);
      c.fill();
    }
  }

  // Premier plan : des montants flous qui passent plus vite que la caméra
  if (rack > 0) {
    layer(1.7);
    group(rack * 0.9, () => {
      for (const x of [SHELF.x - 330]) {
        const at = SHELF.x * 1.7 + (x - SHELF.x) * 1.7;
        const g = c.createLinearGradient(at - 34, 0, at + 34, 0);
        const soft = mode === "dark" ? "4,6,13" : "125,140,179";
        g.addColorStop(0, `rgba(${soft},0)`);
        g.addColorStop(0.35, `rgba(${soft},0.85)`);
        g.addColorStop(0.65, `rgba(${soft},0.85)`);
        g.addColorStop(1, `rgba(${soft},0)`);
        c.fillStyle = g;
        c.fillRect(at - 34, -900, 68, 1500);
      }
    });
  }
  // Le bas de l'image rejoint la couleur de la page
  c.setTransform(dpr, 0, 0, dpr, 0, 0);
  const fade = c.createLinearGradient(0, v.height * 0.86, 0, v.height);
  const rgb = mode === "dark" ? "11,16,32" : "243,245,251";
  fade.addColorStop(0, `rgba(${rgb},0)`);
  fade.addColorStop(1, `rgba(${rgb},${1 - hush})`);
  c.fillStyle = fade;
  c.fillRect(0, v.height * 0.86, v.width, v.height * 0.14);
}
