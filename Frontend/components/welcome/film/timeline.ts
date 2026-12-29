import type { Window4 } from "./content";

export const clamp = (n: number, min = 0, max = 1) => Math.min(max, Math.max(min, n));
export const mix = (a: number, b: number, k: number) => a + (b - a) * k;
/** Passage doux de 0 à 1 quand t va de a à b. */
export const ease = (t: number, a: number, b: number) => {
  const k = clamp((t - a) / (b - a));
  return k * k * (3 - 2 * k);
};

/** Écrans de scroll → temps du film. Lent quand un texte se lit, rapide entre deux scènes. */
const KNOTS: [screens: number, time: number][] = [
  [0, 0], [0.4, 0.08], [1.1, 0.88], [1.8, 1.14], [2.5, 1.88], [3.2, 2.16], [3.9, 2.86],
  [4.5, 3.06], [4.8, 3.2], [5.3, 3.36], [6.0, 3.86], [6.8, 4.28], [7.5, 4.88], [8.6, 5.2],
];
export const SCREENS = KNOTS[KNOTS.length - 1][0];
export const END = KNOTS[KNOTS.length - 1][1];

export function toTime(screens: number) {
  const i = KNOTS.findIndex(([s]) => s >= screens);
  if (i < 0) return END;
  if (i === 0) return 0;
  const [s0, t0] = KNOTS[i - 1];
  const [s1, t1] = KNOTS[i];
  return mix(t0, t1, (screens - s0) / (s1 - s0));
}

/** Présence d'un texte : 0 caché, 1 lisible. */
export const presence = (t: number, [a, b, c, d]: Window4) => ease(t, a, b) * (1 - ease(t, c, d));
