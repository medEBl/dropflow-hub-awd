"use client";

import { useEffect, useRef } from "react";
import gsap from "gsap";
import { reduced } from "@/components/ui/motion";
import { number } from "@/lib/format";
import { CAPTIONS, HERO_OUT, PROFIT, STATUS } from "./content";
import { SCREENS, ease, presence, toTime } from "./timeline";
import { camera, draw, lampAt, project, walletX, type Mode } from "./world";

const mode = (): Mode => (document.documentElement.dataset.theme === "light" ? "light" : "dark");
const amount = (n: number) => `+${number(n, { minimumFractionDigits: 2, maximumFractionDigits: 2 })} TND`;

/** Ajuste la définition du dessin à sa taille à l'écran. */
function fit(canvas: HTMLCanvasElement) {
  const width = canvas.clientWidth;
  const height = canvas.clientHeight;
  const dpr = Math.min(window.devicePixelRatio || 1, width < 760 ? 1.5 : 1.75);
  const w = Math.round(width * dpr);
  const h = Math.round(height * dpr);
  if (canvas.width !== w || canvas.height !== h) {
    canvas.width = w;
    canvas.height = h;
  }
  return { width, height, dpr };
}

/**
 * Le film de l'accueil : une commande suivie du premier écran jusqu'au paiement. Le scroll est le bouton lecture.
 * `children` est le texte du premier écran. Sans animation (réglage du visiteur), chaque scène devient une image fixe.
 */
export default function Film({ children }: { children: React.ReactNode }) {
  const root = useRef<HTMLElement>(null);

  useEffect(() => {
    const film = root.current;
    if (!film) return;
    const get = <T extends HTMLElement>(name: string) => film.querySelector<T>(`[data-film="${name}"]`)!;
    const main = get<HTMLCanvasElement>("canvas");

    if (reduced()) {
      const paint = () =>
        film.querySelectorAll<HTMLCanvasElement>("canvas[data-still]").forEach((canvas) => {
          const c = canvas.getContext("2d");
          const { width, height, dpr } = fit(canvas);
          if (!c || !width) return;
          const t = Number(canvas.dataset.still);
          const view = camera(t, width, height);
          // Ici le texte est à côté : le sujet occupe toute l'image
          const zoom = view.zoom * (view.narrow ? 1.7 : 1.35);
          draw(c, { t, clock: 0.4, intro: 1, mode: mode(), dpr, view: { ...view, zoom, cx: width / 2, cy: height * 0.54 } });
        });
      paint();
      window.addEventListener("resize", paint);
      window.addEventListener("df-theme", paint);
      return () => {
        window.removeEventListener("resize", paint);
        window.removeEventListener("df-theme", paint);
      };
    }

    const c = main.getContext("2d");
    if (!c) return;
    const hero = get("hero");
    const actions = hero.querySelector<HTMLElement>("[data-actions]");
    const captions = CAPTIONS.map(({ id }) => get(id));
    const tag = get("tag");
    const pay = get("pay");
    const hud = get("hud");
    const status = get("status");
    const target = () => {
      const { top, height } = film.getBoundingClientRect();
      const range = height - main.clientHeight;
      return range > 0 ? (Math.min(Math.max(-top, 0), range) / range) * SCREENS : 0;
    };

    let s = target();
    // L'ouverture ne se joue que si l'on arrive en haut de la page
    let intro = s < 0.05 ? 0 : 1;
    let clock = 0;
    let shown = "";
    let running = false;

    const place = (el: HTMLElement, a: number, move: string) => {
      el.style.opacity = a.toFixed(3);
      el.style.transform = move;
    };
    const tick = (_time: number, delta: number) => {
      const dt = Math.min(delta, 100);
      const goal = target();
      s += (goal - s) * (1 - Math.exp(-dt / 120));
      if (Math.abs(goal - s) < 0.0004) s = goal;
      clock += dt / 1000;
      // Si le visiteur scrolle déjà, l'ouverture se termine tout de suite
      intro = s > 0.12 ? 1 : Math.min(1, intro + dt / 1700);
      const t = toTime(s);
      const { width, height, dpr } = fit(main);
      if (!width || !height) return;
      const view = camera(t, width, height);
      draw(c, { t, clock, intro, mode: mode(), view, dpr });

      const h = presence(t, HERO_OUT);
      place(hero, h, `translate3d(0,${(1 - h) * -70}px,0)`);
      if (actions) actions.style.visibility = h < 0.05 ? "hidden" : "visible";
      CAPTIONS.forEach(({ at, from }, i) => {
        const a = presence(t, at);
        const out = t > at[2] ? -0.6 : 1;
        const k = (1 - a) * out;
        place(captions[i], a, `translate3d(${(from.x ?? 0) * k}px,${(from.y ?? 0) * k}px,0)`);
        if (from.wipe) captions[i].style.clipPath = `inset(-10% ${(1 - ease(t, at[0], at[1])) * 100}% -10% -5%)`;
      });

      const lamp = lampAt(t);
      const top = project(view, lamp.x - 60 * lamp.s, lamp.y - 128 * lamp.s);
      const hang = ease(t, 1.82, 1.92);
      place(tag, hang * (1 - ease(t, 2.2, 2.26)), `translate3d(${top.x}px,${top.y}px,0) translate(-78%,-70%) rotate(${-7 + Math.sin(clock * 2) * 1.5 + (1 - hang) * 38}deg)`);
      const purse = project(view, walletX(view.narrow), view.narrow ? -130 : -168);
      const paid = ease(t, 5, 5.12);
      place(pay, ease(t, 4.98, 5.04), `translate3d(${purse.x}px,${purse.y}px,0) translate(-50%,-100%)`);
      pay.textContent = amount(PROFIT * paid);
      place(hud, ease(t, 1.62, 1.76), "");
      const now = STATUS.reduce((last, [from, text]) => (t >= from ? text : last), STATUS[0][1]);
      if (now !== shown) status.textContent = shown = now;
    };

    // En pause dès que le film sort de l'écran ; le navigateur s'occupe des onglets cachés
    const watch = new IntersectionObserver(([entry]) => {
      if (entry.isIntersecting === running) return;
      running = entry.isIntersecting;
      if (running) gsap.ticker.add(tick);
      else gsap.ticker.remove(tick);
    });
    watch.observe(film);
    return () => {
      watch.disconnect();
      gsap.ticker.remove(tick);
    };
  }, []);

  return (
    <section ref={root} className="df-film" style={{ "--screens": SCREENS } as React.CSSProperties}>
      <span id="fonctionnement" className="df-film__anchor" />
      <div className="df-film__stage">
        <canvas data-film="canvas" className="df-film__canvas" aria-hidden />
        <div className="df-film__scene is--hero">
          <div data-film="hero" className="df-film__hero">
            {children}
          </div>
          <canvas data-still={0} className="df-film__still" aria-hidden />
        </div>
        <h2 className="sr-only">Du produit au paiement, en quatre étapes</h2>
        {CAPTIONS.map(({ id, title, text, still }) => (
          <div key={id} className="df-film__scene">
            <div data-film={id} className={`df-film__text is--${id}`}>
              <h3 className="df-film__title">{title}</h3>
              <p className="df-film__lead">{text}</p>
            </div>
            <canvas data-still={still} className="df-film__still" aria-hidden />
          </div>
        ))}
        <span data-film="tag" className="df-film__tag" aria-hidden>
          79 TND
        </span>
        <span data-film="pay" className="df-film__pay" aria-hidden />
        <div data-film="hud" className="df-film__hud" aria-hidden>
          <span>Exemple de commande n° 1042</span>
          <b data-film="status">{STATUS[0][1]}</b>
        </div>
        <p className="df-film__note">Exemple de commande n° 1042 : Salma, Tunis. Lampe de bureau, 79 TND. Votre bénéfice : 30,60 TND.</p>
      </div>
    </section>
  );
}
