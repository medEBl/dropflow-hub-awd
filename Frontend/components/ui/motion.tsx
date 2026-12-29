"use client";

import { useEffect, useLayoutEffect, useRef } from "react";
import gsap from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";
import { number } from "@/lib/format";

let registered = false;
export function setup() {
  if (registered || typeof window === "undefined") return;
  gsap.registerPlugin(ScrollTrigger);
  gsap.defaults({ ease: "expo.out", duration: 0.8 });
  registered = true;
}

/** « Réduire les animations » : l'état change quand même, mais instantanément. */
export const reduced = () => typeof window !== "undefined" && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * Révélation des éléments [data-reveal] à leur entrée dans l'écran.
 * Seuls les nouveaux éléments sont pris en charge : les listes se rafraîchissent toutes seules
 * et les lignes déjà visibles ne doivent pas rejouer leur animation.
 */
export function useEnter<T extends HTMLElement = HTMLDivElement>() {
  const root = useRef<T>(null);
  const triggers = useRef<ScrollTrigger[]>([]);
  const pending = useRef(new Set<HTMLElement>());
  useLayoutEffect(() => {
    setup();
    if (!root.current) return;
    const fresh = Array.from(root.current.querySelectorAll<HTMLElement>("[data-reveal]:not([data-revealed])"));
    if (fresh.length === 0) return;
    fresh.forEach((el) => el.setAttribute("data-revealed", ""));
    if (reduced()) return;
    gsap.set(fresh, { autoAlpha: 0, y: 22 });
    fresh.forEach((el) => pending.current.add(el));
    triggers.current.push(
      ...ScrollTrigger.batch(fresh, {
        start: "top 96%",
        once: true,
        onEnter: (batch) => {
          batch.forEach((el) => pending.current.delete(el as HTMLElement));
          gsap.to(batch, { autoAlpha: 1, y: 0, duration: 0.9, stagger: 0.06, overwrite: true, clearProps: "opacity,visibility,transform" });
        },
      })
    );
  });
  useEffect(
    () => () => {
      triggers.current.forEach((t) => t.kill());
      triggers.current = [];
      // Éléments cachés mais pas encore révélés (double montage de React en dev, démontage) : rendus à l'état initial.
      pending.current.forEach((el) => {
        el.removeAttribute("data-revealed");
        gsap.set(el, { clearProps: "opacity,visibility,transform" });
      });
      pending.current.clear();
    },
    []
  );
  return root;
}

/**
 * Pastille qui glisse entre les éléments d'une barre d'onglets : suit le survol et le clavier,
 * puis revient sur l'élément actif ([data-flip-active]).
 */
export function useFlipPill<T extends HTMLElement = HTMLDivElement>(deps: unknown[] = []) {
  const wrap = useRef<T>(null);
  useEffect(() => {
    setup();
    const root = wrap.current;
    if (!root) return;
    const bg = root.querySelector<HTMLElement>("[data-flip-bg]");
    const items = Array.from(root.querySelectorAll<HTMLElement>("[data-flip-item]"));
    if (!bg || items.length === 0) return;
    const duration = reduced() ? 0 : 0.45;
    let current: HTMLElement | null = null;

    const moveTo = (target: HTMLElement | null, instant = false) => {
      if (!target) {
        gsap.to(bg, { autoAlpha: 0, duration: 0.2 });
        current = null;
        return;
      }
      if (target === current && !instant) return;
      const first = current === null;
      current = target;
      gsap.to(bg, {
        x: target.offsetLeft,
        y: target.offsetTop,
        width: target.offsetWidth,
        height: target.offsetHeight,
        autoAlpha: 1,
        duration: instant || first ? 0 : duration,
      });
    };
    const active = () => root.querySelector<HTMLElement>("[data-flip-active]");
    moveTo(active(), true);

    const onResize = () => moveTo(active(), true);
    window.addEventListener("resize", onResize);
    if (document.fonts) document.fonts.ready.then(onResize);

    const handlers = items.map((item) => {
      const enter = () => moveTo(item);
      const leave = () => moveTo(active());
      item.addEventListener("mouseenter", enter);
      item.addEventListener("focus", enter);
      item.addEventListener("mouseleave", leave);
      item.addEventListener("blur", leave);
      return { item, enter, leave };
    });
    return () => {
      window.removeEventListener("resize", onResize);
      gsap.killTweensOf(bg);
      handlers.forEach(({ item, enter, leave }) => {
        item.removeEventListener("mouseenter", enter);
        item.removeEventListener("focus", enter);
        item.removeEventListener("mouseleave", leave);
        item.removeEventListener("blur", leave);
      });
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
  return wrap;
}

/** Chiffre qui défile jusqu'à sa valeur, puis jusqu'à la suivante quand elle change. */
export function CountUp({ value, decimals = 0, suffix = "", className }: { value: number; decimals?: number; suffix?: string; className?: string }) {
  const el = useRef<HTMLSpanElement>(null);
  const shown = useRef(0);
  const format = (n: number) => number(n, { minimumFractionDigits: decimals, maximumFractionDigits: decimals }) + suffix;
  useEffect(() => {
    const node = el.current;
    if (!node) return;
    if (reduced() || shown.current === value) {
      shown.current = value;
      node.textContent = format(value);
      return;
    }
    setup();
    const state = { n: shown.current };
    const tween = gsap.to(state, { n: value, duration: 1.1, ease: "power3.out", onUpdate: () => (node.textContent = format(state.n)) });
    shown.current = value;
    return () => {
      // Interrompu (nouvelle valeur, double effet de React en dev) : jamais de chiffre figé à mi-chemin.
      tween.kill();
      node.textContent = format(value);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value, decimals, suffix]);
  return (
    <span ref={el} className={className}>
      {format(value)}
    </span>
  );
}

/** Texte d'un bouton. */
export function RollLabel({ children }: { children: React.ReactNode }) {
  return <span>{children}</span>;
}

/** Lueur des cartes qui suit la souris : un seul écouteur pour tout le site. */
export function PointerGlow() {
  useEffect(() => {
    if (!window.matchMedia("(hover: hover) and (pointer: fine)").matches) return;
    const onMove = (e: PointerEvent) => {
      const card = (e.target as Element | null)?.closest?.<HTMLElement>(".df-card.is--link, .df-card.is--glow");
      if (!card) return;
      const r = card.getBoundingClientRect();
      card.style.setProperty("--mx", `${e.clientX - r.left}px`);
      card.style.setProperty("--my", `${e.clientY - r.top}px`);
    };
    window.addEventListener("pointermove", onMove, { passive: true });
    return () => window.removeEventListener("pointermove", onMove);
  }, []);
  return null;
}
