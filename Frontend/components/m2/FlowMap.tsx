"use client";

import { useEffect, useRef, useState } from "react";
import gsap from "gsap";
import { Boxes, PhoneCall, Rabbit, ShieldCheck, Store, type LucideIcon } from "lucide-react";
import type { OrderStatus, ReceivedOrder } from "@/lib/m2";
import { reduced, setup } from "./motion";
import { STATUSES } from "./ui";

type Counts = Record<OrderStatus, number>;
type Point = { x: number; y: number };

const STEPS: { name: string; sub: string; icon: LucideIcon }[] = [
  { name: "Boutique", sub: "Shopify · Woo", icon: Store },
  { name: "M2", sub: "Signature HMAC", icon: ShieldCheck },
  { name: "M1", sub: "Contrôle stock", icon: Boxes },
  { name: "RabbitMQ", sub: "orders.imported", icon: Rabbit },
  { name: "M3", sub: "Confirmation", icon: PhoneCall },
];
const M1 = 2;

const COLOR: Record<OrderStatus, string> = {
  RECEIVED: "var(--df-lit-sky)",
  IMPORTED: "var(--df-lit-aqua)",
  REJECTED: "var(--df-lit-coral)",
  QUARANTINED: "var(--df-lit-amber)",
};
const END_LABEL: Record<OrderStatus, string> = { RECEIVED: "en cours", IMPORTED: "importées", REJECTED: "refusées", QUARANTINED: "quarantaine" };

/* Deux dispositions : une onde horizontale sur grand écran, une colonne sur mobile (sinon le texte devient illisible). */
interface Layout {
  viewBox: string;
  nodes: Point[];
  path: string;
  /** Position de M1 le long du tracé (0 à 1). */
  atM1: number;
  branch: Record<"REJECTED" | "QUARANTINED", { path: string; end: Point }>;
  badge: Record<"RECEIVED" | "IMPORTED", Point>;
  tile: number;
}

const wave: Point[] = [90, 345, 600, 855, 1110].map((x, i) => ({ x, y: i % 2 ? 116 : 176 }));
const WIDE: Layout = {
  viewBox: "0 0 1200 372",
  nodes: wave,
  path: wave.reduce((d, n, i) => {
    if (i === 0) return `M${n.x} ${n.y}`;
    const p = wave[i - 1];
    const mid = (p.x + n.x) / 2;
    return `${d} C${mid} ${p.y}, ${mid} ${n.y}, ${n.x} ${n.y}`;
  }, ""),
  atM1: 0.5, // segments identiques : M1 est exactement au milieu
  branch: {
    REJECTED: { path: "M600 176 C600 290, 470 230, 470 322", end: { x: 470, y: 338 } },
    QUARANTINED: { path: "M600 176 C600 290, 730 230, 730 322", end: { x: 730, y: 338 } },
  },
  badge: { RECEIVED: { x: 345, y: 178 }, IMPORTED: { x: 1110, y: 238 } },
  tile: 30,
};

const column: Point[] = [40, 140, 240, 440, 540].map((y) => ({ x: 44, y }));
const TALL: Layout = {
  viewBox: "0 0 340 580",
  nodes: column,
  path: "M44 40 L44 540",
  atM1: 0.4,
  branch: {
    REJECTED: { path: "M44 240 C44 318, 80 318, 128 318", end: { x: 200, y: 318 } },
    QUARANTINED: { path: "M44 240 C44 366, 80 366, 128 366", end: { x: 200, y: 366 } },
  },
  badge: { RECEIVED: { x: 274, y: 140 }, IMPORTED: { x: 274, y: 540 } },
  tile: 24,
};

const SVG_NS = "http://www.w3.org/2000/svg";
const TAIL = 7; // points de traînée derrière chaque paquet

/** Carte du flux : choisit la disposition selon la largeur de l'écran. */
export default function FlowMap(props: { orders: ReceivedOrder[]; counts: Counts }) {
  const [tall, setTall] = useState<boolean | null>(null);
  useEffect(() => {
    const mq = window.matchMedia("(max-width: 767px)");
    const apply = () => setTall(mq.matches);
    apply();
    mq.addEventListener("change", apply);
    return () => mq.removeEventListener("change", apply);
  }, []);
  if (tall === null) return <div className="df-flow is--pending" />;
  return <FlowCanvas key={tall ? "tall" : "wide"} layout={tall ? TALL : WIDE} tall={tall} {...props} />;
}

/**
 * Chaque commande réelle traverse le parcours sous forme de paquet lumineux : importée, elle atteint M3 ;
 * refusée ou en quarantaine, elle quitte la ligne à M1 par sa branche ; reçue, elle attend M1.
 * Une nouvelle commande (ou un changement de statut) envoie un gros paquet ; entre deux, un trafic
 * d'ambiance reproduit la répartition réelle des statuts.
 */
function FlowCanvas({ orders, counts, layout, tall }: { orders: ReceivedOrder[]; counts: Counts; layout: Layout; tall: boolean }) {
  const svgRef = useRef<SVGSVGElement>(null);
  const pathRef = useRef<SVGPathElement>(null);
  const rejectedRef = useRef<SVGPathElement>(null);
  const quarantinedRef = useRef<SVGPathElement>(null);
  const packetsRef = useRef<SVGGElement>(null);
  const ringsRef = useRef<SVGGElement>(null);
  const live = useRef(new Set<gsap.core.Animation>());
  const countsRef = useRef(counts);
  const known = useRef<Map<string, OrderStatus> | null>(null);
  countsRef.current = counts;

  const keep = <A extends gsap.core.Animation>(animation: A): A => {
    live.current.add(animation);
    return animation;
  };

  /** Onde qui s'élargit à un point donné (arrivée, refus…). */
  const pulse = ({ x, y }: Point, color: string) => {
    if (!ringsRef.current) return;
    const ring = document.createElementNS(SVG_NS, "circle");
    ring.setAttribute("cx", String(x));
    ring.setAttribute("cy", String(y));
    ring.setAttribute("r", String(layout.tile));
    ring.setAttribute("fill", "none");
    ring.style.stroke = color;
    ring.setAttribute("stroke-width", "2");
    ringsRef.current.appendChild(ring);
    const r = layout.tile;
    const tween = keep(
      gsap.fromTo(ring, { attr: { r }, opacity: 0.9 }, {
        attr: { r: r * 2.4 }, opacity: 0, duration: 1.3, ease: "power2.out",
        onComplete: () => { ring.remove(); live.current.delete(tween); },
      })
    );
  };

  /** Envoie un paquet et sa traînée, avec la fin de parcours propre à son statut. */
  const spawn = (status: OrderStatus, big = false) => {
    const group = packetsRef.current;
    const path = pathRef.current;
    if (!group || !path) return;
    const color = COLOR[status];
    const branch = status === "REJECTED" ? rejectedRef.current : status === "QUARANTINED" ? quarantinedRef.current : null;
    const size = big ? 7.5 : 4.5;

    const comet = document.createElementNS(SVG_NS, "g");
    comet.setAttribute("class", "df-flow__packet");
    comet.style.color = color;
    group.appendChild(comet);

    const tl = gsap.timeline({ onComplete: () => { comet.remove(); live.current.delete(tl); } });
    keep(tl);
    for (let i = TAIL; i >= 0; i--) {
      const dot = document.createElementNS(SVG_NS, "circle");
      dot.setAttribute("r", String(size * (1 - i / (TAIL + 2))));
      dot.setAttribute("fill", "currentColor");
      dot.setAttribute("opacity", "0");
      comet.appendChild(dot);
      const at = i * (big ? 0.045 : 0.035);
      const ride = (on: SVGPathElement, end: number) => ({
        motionPath: { path: on, align: on, alignOrigin: [0.5, 0.5] as [number, number], start: 0, end },
      });
      const opacity = i === 0 ? 1 : 0.5 * (1 - i / (TAIL + 1));
      tl.to(dot, { opacity, duration: 0.25, ease: "none" }, at);
      if (status === "IMPORTED") {
        tl.to(dot, { ...ride(path, 1), duration: 3.4, ease: "power1.inOut" }, at).to(dot, { opacity: 0, duration: 0.3 }, at + 3.3);
      } else if (branch) {
        tl.to(dot, { ...ride(path, layout.atM1), duration: 1.8, ease: "sine.in" }, at)
          .to(dot, { ...ride(branch, 1), duration: 1.1, ease: "power2.out", immediateRender: false }, at + 1.8)
          .to(dot, { opacity: 0, duration: 0.3 }, at + 2.8);
      } else {
        tl.to(dot, { ...ride(path, layout.atM1 * 0.9), duration: 2.2, ease: "power1.out" }, at).to(dot, { opacity: 0, duration: 0.5 }, at + 2.3);
      }
    }
    if (big) tl.call(() => pulse(layout.nodes[0], color), [], 0);
    if (status === "IMPORTED") tl.call(() => pulse(layout.nodes[4], color), [], 3.3);
    if (branch) tl.call(() => pulse(layout.nodes[M1], color), [], 1.75);
  };

  /* Tracé qui se dessine, puis trafic d'ambiance pondéré par les vrais statuts. */
  useEffect(() => {
    setup();
    const svg = svgRef.current;
    if (!svg || reduced()) return;
    const running = live.current;
    const intro = gsap.timeline();
    intro
      .fromTo(svg.querySelectorAll("[data-flow-draw]"), { drawSVG: "0% 0%" }, { drawSVG: "0% 100%", duration: 1.8, ease: "expo.inOut" })
      .fromTo(svg.querySelectorAll("[data-flow-tile]"), { scale: 0, transformOrigin: "50% 50%" }, { scale: 1, duration: 0.8, stagger: 0.1, ease: "back.out(1.7)" }, 0.3)
      .fromTo(svg.querySelectorAll("[data-flow-fade]"), { opacity: 0 }, { opacity: 1, duration: 0.6, stagger: 0.05 }, 0.7)
      .set(svg.querySelectorAll("[data-flow-draw]"), { clearProps: "strokeDasharray,strokeDashoffset" });

    let call: gsap.core.Tween | null = null;
    const tick = () => {
      const c = countsRef.current;
      const total = STATUSES.reduce((s, k) => s + c[k], 0);
      if (total > 0 && !document.hidden) {
        let r = Math.random() * total;
        spawn(STATUSES.find((k) => (r -= c[k]) < 0) ?? "IMPORTED");
      }
      call = gsap.delayedCall(gsap.utils.random(0.6, 1.2), tick);
    };
    call = gsap.delayedCall(1.6, tick);
    const packets = packetsRef.current;
    const rings = ringsRef.current;
    return () => {
      intro.revert();
      call?.kill();
      running.forEach((a) => a.kill());
      running.clear();
      packets?.replaceChildren();
      rings?.replaceChildren();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /* Nouvelle commande ou changement de statut : gros paquet. Le premier chargement ne fait qu'inventorier. */
  useEffect(() => {
    const seen = known.current;
    if (orders.length === 0 && !seen) return;
    known.current = new Map(orders.map((o) => [o.id, o.status]));
    if (!seen || reduced()) return;
    orders
      .filter((o) => seen.get(o.id) !== o.status)
      .slice(0, 8)
      .forEach((o, i) => keep(gsap.delayedCall(i * 0.25, () => spawn(o.status, true))));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [orders]);

  const chip = ({ x, y }: Point, status: OrderStatus) => {
    const w = tall ? (status === "RECEIVED" || status === "IMPORTED" ? 118 : 138) : 148;
    return (
      <g key={status} data-flow-fade transform={`translate(${x} ${y})`} style={{ color: COLOR[status] }}>
        <rect className="df-flow__chip" x={-w / 2} y={-16} width={w} height={32} rx={16} />
        <text textAnchor="middle" dy={5}>
          <tspan className="df-flow__count">{counts[status]}</tspan>
          <tspan className="df-flow__end" dx={7}>
            {END_LABEL[status]}
          </tspan>
        </text>
      </g>
    );
  };

  const summary = STATUSES.map((s) => `${counts[s]} ${END_LABEL[s]}`).join(", ");
  return (
    <div className="df-flow">
      <svg ref={svgRef} viewBox={layout.viewBox} role="img" aria-label={`Parcours des commandes : boutique, M2, M1, RabbitMQ, M3. ${summary}.`}>
        <path ref={rejectedRef} data-flow-draw className="df-flow__branch" style={{ stroke: COLOR.REJECTED }} d={layout.branch.REJECTED.path} />
        <path ref={quarantinedRef} data-flow-draw className="df-flow__branch" style={{ stroke: COLOR.QUARANTINED }} d={layout.branch.QUARANTINED.path} />
        <path ref={pathRef} data-flow-draw className="df-flow__track" d={layout.path} />
        <path className="df-flow__current" d={layout.path} />
        <g ref={ringsRef} />
        <g ref={packetsRef} />
        {layout.nodes.map((n, i) => {
          const { name, sub, icon: Icon } = STEPS[i];
          const t = layout.tile;
          return (
            <g key={name}>
              <g data-flow-tile>
                <rect className={`df-flow__tile ${i === 1 ? "is--self" : ""}`} x={n.x - t} y={n.y - t} width={t * 2} height={t * 2} rx={t * 0.5} />
                <Icon className="df-flow__icon" x={n.x - t * 0.42} y={n.y - t * 0.42} width={t * 0.84} height={t * 0.84} strokeWidth={1.75} />
              </g>
              <g data-flow-fade>
                <text x={tall ? n.x + 42 : n.x} y={tall ? n.y - 2 : n.y - 66} textAnchor={tall ? "start" : "middle"} className="df-flow__name">
                  {name}
                </text>
                <text x={tall ? n.x + 42 : n.x} y={tall ? n.y + 16 : n.y - 46} textAnchor={tall ? "start" : "middle"} className="df-flow__sub">
                  {sub}
                </text>
              </g>
            </g>
          );
        })}
        {chip(layout.badge.RECEIVED, "RECEIVED")}
        {chip(layout.branch.REJECTED.end, "REJECTED")}
        {chip(layout.branch.QUARANTINED.end, "QUARANTINED")}
        {chip(layout.badge.IMPORTED, "IMPORTED")}
      </svg>
    </div>
  );
}
