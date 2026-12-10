"use client";

import { useEffect, useRef } from "react";
import gsap from "gsap";
import type { OrderStatus, ReceivedOrder } from "@/lib/m2";
import { reduced, setup } from "./motion";
import { STATUSES, STATUS_META } from "./ui";

type Counts = Record<OrderStatus, number>;

/* Cinq étapes du parcours, sur une onde régulière : chaque segment a la même longueur,
   donc l'étape i se trouve exactement à la progression i / 4 le long du tracé. */
const NODES = [
  { name: "Boutique", sub: "Shopify · Woo", x: 70, y: 190 },
  { name: "M2", sub: "Signature HMAC", x: 285, y: 110 },
  { name: "M1", sub: "Contrôle stock", x: 500, y: 190 },
  { name: "RabbitMQ", sub: "orders.imported", x: 715, y: 110 },
  { name: "M3", sub: "Confirmation", x: 930, y: 190 },
];
const PATH = NODES.reduce((d, n, i) => {
  if (i === 0) return `M${n.x} ${n.y}`;
  const p = NODES[i - 1];
  const mid = (p.x + n.x) / 2;
  return `${d} C${mid} ${p.y}, ${mid} ${n.y}, ${n.x} ${n.y}`;
}, "");
const AT_M1 = 0.5;

const COLOR: Record<OrderStatus, string> = {
  RECEIVED: "var(--df-sky)",
  IMPORTED: "var(--df-aqua)",
  REJECTED: "var(--df-coral)",
  QUARANTINED: "var(--df-amber)",
};
const SVG_NS = "http://www.w3.org/2000/svg";

/**
 * Carte du flux en direct. Chaque commande réelle traverse le parcours sous forme de paquet lumineux :
 * importée, elle atteint M3 ; refusée, elle décroche à M1 ; en quarantaine, elle clignote à M1 ;
 * reçue, elle attend la vérification de M1. Une nouvelle commande (ou un changement de statut)
 * envoie un gros paquet ; entre deux, un trafic d'ambiance reproduit la répartition réelle des statuts.
 */
export default function FlowMap({ orders, counts }: { orders: ReceivedOrder[]; counts: Counts }) {
  const svgRef = useRef<SVGSVGElement>(null);
  const pathRef = useRef<SVGPathElement>(null);
  const packetsRef = useRef<SVGGElement>(null);
  const nodesRef = useRef<SVGGElement>(null);
  const countsRef = useRef(counts);
  const known = useRef<Map<string, OrderStatus> | null>(null);
  countsRef.current = counts;

  /** Anneau qui s'élargit sur une étape (arrivée, refus…). */
  const pulse = (index: number, color: string) => {
    const g = nodesRef.current;
    if (!g) return;
    const n = NODES[index];
    const ring = document.createElementNS(SVG_NS, "circle");
    ring.setAttribute("cx", String(n.x));
    ring.setAttribute("cy", String(n.y));
    ring.setAttribute("r", "16");
    ring.setAttribute("fill", "none");
    ring.setAttribute("stroke", color);
    ring.setAttribute("stroke-width", "2");
    g.prepend(ring);
    gsap.fromTo(ring, { attr: { r: 16 }, opacity: 0.9 }, { attr: { r: 46 }, opacity: 0, duration: 1.2, ease: "power2.out", onComplete: () => ring.remove() });
  };

  /** Envoie un paquet sur le tracé, avec la fin de parcours propre à son statut. */
  const spawn = (status: OrderStatus, big = false) => {
    const group = packetsRef.current;
    const path = pathRef.current;
    if (!group || !path) return;
    const color = COLOR[status];
    const dot = document.createElementNS(SVG_NS, "circle");
    dot.setAttribute("r", big ? "7.5" : "4.5");
    dot.setAttribute("fill", color);
    dot.setAttribute("class", "df-flow__packet");
    dot.style.color = color;
    group.appendChild(dot);

    const ride = (end: number, duration: number) => ({
      motionPath: { path, align: path, alignOrigin: [0.5, 0.5] as [number, number], start: 0, end },
      duration,
      ease: "power1.inOut",
    });
    const tl = gsap.timeline({ onComplete: () => dot.remove() });
    tl.set(dot, { opacity: 0 }).to(dot, { opacity: big ? 1 : 0.75, duration: 0.3 }, 0);
    if (big) tl.call(() => pulse(0, color), [], 0);

    if (status === "IMPORTED") {
      tl.to(dot, ride(1, big ? 3.6 : 3), 0)
        .call(() => pulse(4, color))
        .to(dot, { opacity: 0, attr: { r: big ? 14 : 9 }, duration: 0.5 });
    } else if (status === "REJECTED") {
      tl.to(dot, ride(AT_M1, big ? 2.2 : 1.8), 0)
        .call(() => pulse(2, color))
        .to(dot, { y: "+=70", x: "+=18", opacity: 0, duration: 0.9, ease: "power2.in" });
    } else if (status === "QUARANTINED") {
      tl.to(dot, ride(AT_M1, big ? 2.2 : 1.8), 0)
        .call(() => pulse(2, color))
        .to(dot, { opacity: 0.2, duration: 0.25, repeat: 5, yoyo: true, ease: "none" })
        .to(dot, { opacity: 0, duration: 0.4 });
    } else {
      tl.to(dot, ride(AT_M1 - 0.06, big ? 2.4 : 2.2), 0).to(dot, { opacity: 0, duration: 0.6 });
    }
  };

  /* Tracé qui se dessine, puis trafic d'ambiance pondéré par les vrais statuts. */
  useEffect(() => {
    setup();
    if (reduced()) return;
    const track = svgRef.current?.querySelectorAll("[data-flow-draw]");
    const nodes = svgRef.current?.querySelectorAll("[data-flow-node]");
    const intro = gsap.timeline();
    if (track) intro.fromTo(track, { drawSVG: "0% 0%" }, { drawSVG: "0% 100%", duration: 2, ease: "expo.inOut" });
    if (nodes) intro.fromTo(nodes, { scale: 0, transformOrigin: "50% 50%" }, { scale: 1, duration: 0.8, stagger: 0.12, ease: "back.out(2)" }, 0.4);

    let call: gsap.core.Tween | null = null;
    const tick = () => {
      const c = countsRef.current;
      const total = STATUSES.reduce((s, k) => s + c[k], 0);
      if (total > 0) {
        let r = Math.random() * total;
        const status = STATUSES.find((k) => (r -= c[k]) < 0) ?? "IMPORTED";
        spawn(status);
      }
      call = gsap.delayedCall(gsap.utils.random(0.7, 1.4), tick);
    };
    call = gsap.delayedCall(1.6, tick);
    return () => {
      intro.kill();
      call?.kill();
      if (packetsRef.current) {
        gsap.killTweensOf(packetsRef.current.children);
        packetsRef.current.replaceChildren();
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /* Nouvelle commande ou changement de statut : gros paquet. Le premier chargement ne fait qu'inventorier. */
  useEffect(() => {
    const seen = known.current;
    const next = new Map(orders.map((o) => [o.id, o.status]));
    known.current = next;
    if (!seen || reduced()) return;
    orders.forEach((o, i) => {
      if (seen.get(o.id) !== o.status) gsap.delayedCall(i * 0.25, () => spawn(o.status, true));
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [orders]);

  const badge = (x: number, y: number, value: number, status: OrderStatus) => (
    <g transform={`translate(${x} ${y})`}>
      <rect x={-22} y={-12} width={44} height={24} rx={12} fill={COLOR[status]} fillOpacity={0.12} stroke={COLOR[status]} strokeOpacity={0.4} />
      <text textAnchor="middle" dy={4.5} className="df-flow__count" fill={COLOR[status]}>
        {value}
      </text>
    </g>
  );

  return (
    <div className="df-flow">
      <svg ref={svgRef} viewBox="0 0 1000 300" role="img" aria-label="Parcours des commandes : boutique, M2, M1, RabbitMQ, M3">
        <defs>
          <linearGradient id="df-flow-grad" x1="0" x2="1" y1="0" y2="0">
            <stop offset="0%" stopColor="var(--df-sky)" />
            <stop offset="60%" stopColor="var(--df-aqua)" />
            <stop offset="100%" stopColor="var(--df-aqua)" />
          </linearGradient>
        </defs>
        <path ref={pathRef} data-flow-draw className="df-flow__track" d={PATH} />
        <path data-flow-draw className="df-flow__current" d={PATH} />
        <g ref={nodesRef}>
          {NODES.map((n, i) => {
            const below = n.y > 150;
            return (
              <g key={n.name} data-flow-node>
                <circle className="df-flow__ring" cx={n.x} cy={n.y} r={16} />
                <circle className="df-flow__core" cx={n.x} cy={n.y} r={5} style={i === 2 ? { fill: "var(--df-text)", filter: "none" } : undefined} />
                <text x={n.x} y={below ? n.y + 50 : n.y - 58} textAnchor="middle" className="df-flow__name">
                  {n.name}
                </text>
                <text x={n.x} y={below ? n.y + 70 : n.y - 38} textAnchor="middle" className="df-flow__sub">
                  {n.sub}
                </text>
              </g>
            );
          })}
        </g>
        <g ref={packetsRef} />
        {badge(285, 165, counts.RECEIVED, "RECEIVED")}
        {badge(475, 118, counts.REJECTED, "REJECTED")}
        {badge(525, 118, counts.QUARANTINED, "QUARANTINED")}
        {badge(930, 128, counts.IMPORTED, "IMPORTED")}
      </svg>
      <ul className="flex flex-wrap gap-x-[1.5em] gap-y-[0.5em] pt-[0.5em]">
        {STATUSES.map((s) => (
          <li key={s} className="flex items-center gap-[0.5em] df-small">
            <span className="w-[0.5em] h-[0.5em] rounded-full" style={{ background: COLOR[s], boxShadow: `0 0 0.6em ${COLOR[s]}` }} />
            {STATUS_META[s].label}
          </li>
        ))}
      </ul>
    </div>
  );
}
