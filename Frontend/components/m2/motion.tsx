"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import gsap from "gsap";
import { CustomEase } from "gsap/CustomEase";
import { DrawSVGPlugin } from "gsap/DrawSVGPlugin";
import { MotionPathPlugin } from "gsap/MotionPathPlugin";
import { ScrambleTextPlugin } from "gsap/ScrambleTextPlugin";
import { ScrollTrigger } from "gsap/ScrollTrigger";

/* Plugins et courbes, enregistrés une seule fois côté navigateur. */
let registered = false;
export function setup() {
  if (registered || typeof window === "undefined") return;
  gsap.registerPlugin(CustomEase, DrawSVGPlugin, MotionPathPlugin, ScrambleTextPlugin, ScrollTrigger);
  CustomEase.create("flow", "M0,0 C0.625,0.05 0,1 1,1");
  CustomEase.create("snap", "M0,0 C0.32,0.72 0,1 1,1");
  gsap.defaults({ ease: "flow", duration: 0.8 });
  registered = true;
}

/** « Réduire les animations » : l'état change quand même, mais instantanément. */
export const reduced = () => typeof window !== "undefined" && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * Révélation des éléments [data-reveal] à leur entrée dans l'écran (ScrollTrigger.batch).
 * Seuls les nouveaux éléments sont pris en charge : les listes se rafraîchissent toutes les 3-5 s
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
    gsap.set(fresh, { autoAlpha: 0, y: "2em" });
    fresh.forEach((el) => pending.current.add(el));
    triggers.current.push(
      ...ScrollTrigger.batch(fresh, {
        start: "top 92%",
        once: true,
        onEnter: (batch) => {
          batch.forEach((el) => pending.current.delete(el as HTMLElement));
          gsap.to(batch, { autoAlpha: 1, y: 0, duration: 1.1, stagger: 0.05, overwrite: true, clearProps: "opacity,visibility,transform" });
        },
      })
    );
  });
  useEffect(
    () => () => {
      triggers.current.forEach((t) => t.kill());
      triggers.current = [];
      // Éléments cachés mais pas encore révélés (double montage de React en dev, démontage) :
      // on les rend à l'état initial pour que le prochain passage les reprenne. Sinon ils restent invisibles.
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

/** Apparition d'un seul élément (fenêtre, tiroir) à son montage. */
export function useIntro<T extends HTMLElement = HTMLDivElement>(from: gsap.TweenVars) {
  const el = useRef<T>(null);
  useLayoutEffect(() => {
    setup();
    if (!el.current || reduced()) return;
    const tween = gsap.from(el.current, { duration: 0.7, ease: "flow", clearProps: "opacity,visibility,transform", ...from });
    return () => {
      // revert() et non kill() : en StrictMode (dev) l'effet est rejoué ; kill() laisserait l'élément
      // à l'état « from » (autoAlpha: 0 → visibility: hidden), et le 2e passage animerait de caché vers caché.
      tween.revert();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return el;
}

/** Titre révélé mot par mot depuis un masque, avec une légère rotation qui se redresse. */
export function SplitHeading({
  text,
  as: Tag = "h1",
  className = "",
  delay = 0,
  accent,
}: {
  text: string;
  as?: "h1" | "h2" | "h3";
  className?: string;
  delay?: number;
  /** Mot mis en valeur par le dégradé animé. */
  accent?: string;
}) {
  const ref = useRef<HTMLHeadingElement>(null);
  useLayoutEffect(() => {
    setup();
    const words = ref.current?.querySelectorAll<HTMLElement>("[data-split-word]");
    if (!words?.length || reduced()) return;
    const tween = gsap.fromTo(
      words,
      { yPercent: 115, rotate: 4 },
      { yPercent: 0, rotate: 0, duration: 1.2, stagger: 0.06, delay, transformOrigin: "0% 100%", clearProps: "transform" }
    );
    return () => {
      tween.kill();
    };
  }, [text, delay]);
  const words = text.split(" ");
  return (
    <Tag ref={ref} className={className} aria-label={text}>
      {words.map((word, i) => (
        <span key={i} aria-hidden className="df-split__mask">
          <span data-split-word className={`df-split__word ${word === accent ? "df-grad" : ""}`}>
            {word}
            {i < words.length - 1 ? " " : ""}
          </span>
        </span>
      ))}
    </Tag>
  );
}

/**
 * Pastille qui glisse entre les éléments d'une barre segmentée. Sous React, l'indicateur reste à sa
 * place dans le DOM : on mesure la cible et on anime position et taille.
 * Suit le survol et le focus clavier, puis revient sur l'élément actif ([data-flip-active]).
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
    const duration = reduced() ? 0 : 0.5;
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
        ease: "flow",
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

/** Chiffre qui se « décode » (ScrambleText) quand sa valeur change. */
export function CountUp({ value, className }: { value: number; className?: string }) {
  const el = useRef<HTMLSpanElement>(null);
  useEffect(() => {
    setup();
    const node = el.current;
    const target = String(value);
    if (!node || node.textContent === target) return;
    if (reduced()) {
      node.textContent = target;
      return;
    }
    const tween = gsap.to(node, { duration: 1.1, ease: "none", scrambleText: { text: target, chars: "0123456789", speed: 0.6 } });
    return () => {
      // Animation interrompue (double effet de React en dev, nouvelle valeur) : jamais de compteur figé à mi-chemin.
      tween.kill();
      node.textContent = target;
    };
  }, [value]);
  return (
    <span ref={el} className={className}>
      0
    </span>
  );
}

/** Libellé de bouton qui roule au survol (deux libellés empilés, transition CSS). */
export function RollLabel({ children }: { children: string }) {
  return (
    <span className="df-btn__roll">
      <span className="df-btn__label">{children}</span>
      <span className="df-btn__label" aria-hidden>
        {children}
      </span>
    </span>
  );
}

/**
 * Effets globaux de l'écran : l'aurore dérive lentement, les cartes suivent le pointeur (projecteur),
 * les éléments [data-magnetic] sont attirés par la souris. Un seul écouteur pour toute la page.
 */
export function ShellEffects() {
  useEffect(() => {
    setup();
    const tweens: gsap.core.Tween[] = [];
    if (!reduced()) {
      document.querySelectorAll<HTMLElement>("[data-aurora]").forEach((blob, i) => {
        tweens.push(
          gsap.to(blob, {
            xPercent: gsap.utils.random(-25, 25),
            yPercent: gsap.utils.random(-20, 20),
            scale: gsap.utils.random(0.85, 1.2),
            duration: 14 + i * 4,
            ease: "sine.inOut",
            repeat: -1,
            yoyo: true,
            repeatRefresh: true,
          })
        );
      });
    }

    const finePointer = window.matchMedia("(hover: hover) and (pointer: fine)").matches;
    let magnet: HTMLElement | null = null;
    const onMove = (e: PointerEvent) => {
      const target = e.target as Element | null;
      const card = target?.closest?.<HTMLElement>(".df-card, .df-stage");
      if (card) {
        const r = card.getBoundingClientRect();
        card.style.setProperty("--mx", `${e.clientX - r.left}px`);
        card.style.setProperty("--my", `${e.clientY - r.top}px`);
      }
      if (!finePointer || reduced()) return;
      const m = target?.closest?.<HTMLElement>("[data-magnetic]") ?? null;
      if (magnet && magnet !== m) {
        gsap.to(magnet, { x: 0, y: 0, duration: 0.9, ease: "elastic.out(1, 0.4)" });
      }
      magnet = m;
      if (m) {
        const r = m.getBoundingClientRect();
        gsap.to(m, { x: (e.clientX - r.left - r.width / 2) * 0.3, y: (e.clientY - r.top - r.height / 2) * 0.4, duration: 0.5, ease: "power3.out" });
      }
    };
    window.addEventListener("pointermove", onMove, { passive: true });
    return () => {
      window.removeEventListener("pointermove", onMove);
      tweens.forEach((t) => t.kill());
    };
  }, []);
  return null;
}

/** Logo animé : une onde qui se dessine en boucle, avec un point qui la parcourt. */
export function FlowGlyph() {
  const ref = useRef<SVGSVGElement>(null);
  useEffect(() => {
    setup();
    const svg = ref.current;
    if (!svg || reduced()) return;
    const path = svg.querySelector("path")!;
    const dot = svg.querySelector("circle")!;
    const tl = gsap.timeline({ repeat: -1, repeatDelay: 1.2 });
    tl.fromTo(path, { drawSVG: "0% 0%" }, { drawSVG: "0% 100%", duration: 1.1, ease: "flow" })
      .to(dot, { duration: 1.4, ease: "power1.inOut", motionPath: { path, align: path, alignOrigin: [0.5, 0.5] } }, 0)
      .to(path, { drawSVG: "100% 100%", duration: 0.9, ease: "flow" }, 1.3);
    return () => {
      tl.kill();
    };
  }, []);
  return (
    <svg ref={ref} viewBox="0 0 24 24" aria-hidden>
      <path d="M2 16 C 6 16, 7 6, 12 6 S 18 18, 22 8" fill="none" stroke="var(--df-accent)" strokeWidth="2.2" strokeLinecap="round" />
      <circle r="2.2" cx="2" cy="16" fill="#ffffff" />
    </svg>
  );
}

/**
 * Chargement d'entrée : une ligne de flux se dessine à travers l'écran, le mot DropFlow se forme
 * lettre par lettre, le compteur se décode, puis le rideau s'efface. Une fois par session d'onglet.
 */
export function IntroLoader({ word = "DropFlow" }: { word?: string }) {
  const [show, setShow] = useState(false);
  const root = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (reduced() || sessionStorage.getItem("df:intro2") === "1") return;
    sessionStorage.setItem("df:intro2", "1");
    setShow(true);
  }, []);

  useLayoutEffect(() => {
    if (!show || !root.current) return;
    setup();
    const el = root.current;
    const paths = el.querySelectorAll("[data-loader-path]");
    const letters = el.querySelectorAll("[data-loader-letter]");
    const count = el.querySelector("[data-loader-count]");
    const tl = gsap.timeline({ onComplete: () => setShow(false) });
    tl.fromTo(paths, { drawSVG: "0% 0%" }, { drawSVG: "0% 100%", duration: 1.4, stagger: 0.15, ease: "expo.inOut" })
      .fromTo(letters, { yPercent: 120, rotate: 6 }, { yPercent: 0, rotate: 0, stagger: 0.04, duration: 1, ease: "expo.out" }, 0.4)
      .to(count, { duration: 1.3, scrambleText: { text: "100", chars: "0123456789" } }, 0.2)
      .to(paths, { drawSVG: "100% 100%", duration: 0.9, ease: "expo.inOut" }, ">-0.1")
      .to(letters, { yPercent: -120, stagger: 0.025, duration: 0.7, ease: "expo.in" }, "<")
      .to(el, { clipPath: "inset(0% 0% 100% 0%)", duration: 0.9, ease: "expo.inOut" }, ">-0.2");
    return () => {
      tl.kill();
    };
  }, [show]);

  if (!show) return null;
  return (
    <div ref={root} className="df-loader" aria-hidden style={{ clipPath: "inset(0% 0% 0% 0%)" }}>
      <svg viewBox="0 0 1440 900" preserveAspectRatio="none">
        <path data-loader-path className="df-loader__path" d="M-20 640 C 260 640, 360 260, 720 260 S 1180 700, 1460 420" />
        <path data-loader-path className="df-loader__path" style={{ stroke: "var(--df-sky)", opacity: 0.6 }} d="M-20 700 C 300 700, 420 330, 720 330 S 1140 760, 1460 500" />
      </svg>
      <div className="df-loader__word">
        {word.split("").map((c, i) => (
          <span key={i} data-loader-letter className={`df-loader__letter ${i >= 4 ? "df-grad" : ""}`}>
            {c}
          </span>
        ))}
      </div>
      <div className="df-loader__meta">
        <span>M2 · INTEGRATION SERVICE</span>
        <span>
          <span data-loader-count>000</span>%
        </span>
      </div>
    </div>
  );
}
