"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { gsap } from "gsap";
import { CustomEase } from "gsap/CustomEase";

const LINKS = [
  { href: "/integrations", label: "Boutiques", nr: "01", match: (p: string) => p === "/integrations" || p.startsWith("/integrations/shops") },
  { href: "/integrations/logs", label: "Journal", nr: "02", match: (p: string) => p.startsWith("/integrations/logs") },
  { href: "/dashboard", label: "Accueil", nr: "03", match: (p: string) => p === "/dashboard" },
];

const TOOLS = [
  { href: "http://localhost:8082/swagger-ui.html", label: "Swagger M2" },
  { href: "http://localhost:8761", label: "Eureka" },
  { href: "http://localhost:15672", label: "RabbitMQ" },
];

/**
 * Menu latéral à balayage (d'après le pen Osmo « Side Navigation with Wipe Effect ») :
 * trois panneaux glissent l'un après l'autre, les titres montent en pivotant, les détails apparaissent en fondu.
 * Une seule timeline, vidée puis reconstruite à chaque bascule : un double clic n'a jamais d'à-coup.
 */
export default function SideMenu() {
  const pathname = usePathname();
  const [open, setOpen] = useState(false);
  const nav = useRef<HTMLDivElement>(null);
  const btn = useRef<HTMLButtonElement>(null);
  const tl = useRef<gsap.core.Timeline | null>(null);

  useEffect(() => {
    gsap.registerPlugin(CustomEase);
    if (!CustomEase.get("df-main")) CustomEase.create("df-main", "0.65, 0.01, 0.05, 0.99");
    gsap.set(nav.current, { display: "none" });
    tl.current = gsap.timeline({ defaults: { ease: "df-main", duration: 0.7 } });
    return () => {
      tl.current?.kill();
      document.documentElement.removeAttribute("data-df-menu-open");
    };
  }, []);

  useEffect(() => {
    const root = nav.current;
    const t = tl.current;
    if (!root || !t || !btn.current) return;
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    t.timeScale(reduced ? 100 : 1);
    const q = gsap.utils.selector(root);
    const texts = btn.current.querySelectorAll("[data-menu-text]");
    const icon = btn.current.querySelector("[data-menu-icon]");

    document.documentElement.toggleAttribute("data-df-menu-open", open);
    if (open) {
      t.clear()
        .set(root, { display: "block" })
        .set(q("[data-menu-panel]"), { xPercent: 0 }, "<")
        .fromTo(texts, { yPercent: 0 }, { yPercent: -100, stagger: 0.2 })
        .fromTo(icon, { rotate: 0 }, { rotate: 315 }, "<")
        .fromTo(q("[data-menu-overlay]"), { autoAlpha: 0 }, { autoAlpha: 1 }, "<")
        .fromTo(q("[data-menu-layer]"), { xPercent: 101 }, { xPercent: 0, stagger: 0.12, duration: 0.575 }, "<")
        .fromTo(q("[data-menu-link]"), { yPercent: 140, rotate: 10 }, { yPercent: 0, rotate: 0, stagger: 0.05 }, "<+=0.35")
        .fromTo(q("[data-menu-fade]"), { autoAlpha: 0, yPercent: 50 }, { autoAlpha: 1, yPercent: 0, stagger: 0.04 }, "<+=0.2");
      (root.querySelector("[data-menu-link]") as HTMLElement | null)?.focus({ preventScroll: true });
    } else if (root.style.display !== "none") {
      t.clear()
        .to(q("[data-menu-overlay]"), { autoAlpha: 0 })
        .to(q("[data-menu-panel]"), { xPercent: 120 }, "<")
        .to(texts, { yPercent: 0 }, "<")
        .to(icon, { rotate: 0 }, "<")
        .set(root, { display: "none" });
    }
  }, [open]);

  // Échap ferme le menu et rend le focus au bouton ; changer de page le ferme aussi.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && open) {
        setOpen(false);
        btn.current?.focus();
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open]);
  useEffect(() => setOpen(false), [pathname]);

  return (
    <>
      <button
        ref={btn}
        type="button"
        className="df-menu-btn"
        aria-expanded={open}
        aria-controls="df-side-menu"
        aria-label={open ? "Fermer le menu" : "Ouvrir le menu"}
        onClick={() => setOpen((o) => !o)}
      >
        <span className="df-menu-btn__text" aria-hidden>
          <span data-menu-text>Menu</span>
          <span data-menu-text>Fermer</span>
        </span>
        <span className="df-menu-btn__icon-wrap" aria-hidden>
          <svg data-menu-icon className="df-menu-btn__icon" viewBox="0 0 16 16" fill="none">
            <path d="M7.33 16V0h1.34v16z" fill="currentColor" />
            <path d="M16 8.67H0V7.33h16z" fill="currentColor" />
          </svg>
        </span>
      </button>

      <div ref={nav} id="df-side-menu" className="df-menu" role="dialog" aria-modal="true" aria-label="Menu M2">
        <div data-menu-overlay className="df-menu__overlay" onClick={() => setOpen(false)} />
        <nav data-menu-panel className="df-menu__panel">
          <div className="df-menu__bg" aria-hidden>
            <div data-menu-layer className="df-menu__layer is--first" />
            <div data-menu-layer className="df-menu__layer is--second" />
            <div data-menu-layer className="df-menu__layer" />
          </div>
          <div className="df-menu__inner">
            <ul className="df-menu__list">
              {LINKS.map(({ href, label, nr, match }) => {
                const active = match(pathname);
                return (
                  <li key={href} className="df-menu__item">
                    <Link
                      href={href}
                      data-menu-link
                      className="df-menu__link"
                      aria-current={active ? "page" : undefined}
                      onClick={() => setOpen(false)}
                    >
                      <span className="df-menu__heading">{label}</span>
                      <span className="df-menu__eyebrow">{nr}</span>
                      <span className="df-menu__link-bg" />
                    </Link>
                  </li>
                );
              })}
            </ul>
            <div className="df-menu__details">
              <p data-menu-fade className="df-small df-mono uppercase">Outils de développement</p>
              <div className="df-menu__socials">
                {TOOLS.map(({ href, label }) => (
                  <a key={href} data-menu-fade href={href} target="_blank" rel="noreferrer" className="df-textlink">
                    {label}
                  </a>
                ))}
              </div>
            </div>
          </div>
        </nav>
      </div>
    </>
  );
}
