"use client";

import { useEffect, useId, useRef, useState } from "react";
import { number } from "@/lib/format";

export interface Point {
  label: string;
  value: number;
}

const HEIGHT = 230;
const PAD = { top: 14, right: 12, bottom: 28, left: 8 };

/** Graduations rondes : 0, 50, 100… (trois ou quatre lignes). `whole` : jamais de demi-commande. */
function ticks(min: number, max: number, whole: boolean): number[] {
  const raw = (max - min || 1) / 3;
  const power = 10 ** Math.floor(Math.log10(raw));
  const step = whole && raw < 1 ? 1 : [1, 2, 2.5, 5, 10].map((n) => n * power).find((n) => n >= raw && (!whole || Number.isInteger(n)))!;
  const first = Math.floor(min / step) * step;
  return Array.from({ length: Math.ceil((max - first) / step) + 1 }, (_, i) => first + i * step);
}

/** Largeur réelle du graphique : les textes gardent leur taille sur téléphone. */
function useWidth() {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const observer = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width));
    observer.observe(el);
    return () => observer.disconnect();
  }, []);
  return [ref, width] as const;
}

interface ChartProps {
  points: Point[];
  /** Ce que montre le graphique, lu par les lecteurs d'écran. */
  title: string;
  format?: (value: number) => string;
  color?: string;
}

/** Courbe d'une seule mesure dans le temps. Survol ou flèches du clavier : la valeur de chaque point. */
export function AreaChart({ points, title, format = String, color = "var(--df-accent)" }: ChartProps) {
  const [ref, width] = useWidth();
  const [active, setActive] = useState<number | null>(null);
  const fill = useId();
  const values = points.map((p) => p.value);
  const scale = ticks(Math.min(0, ...values), Math.max(1, ...values), values.every(Number.isInteger));
  const [low, high] = [scale[0], scale[scale.length - 1]];
  const axis = Math.max(...scale.map((t) => compact(t).length)) * 7 + 12;
  const left = PAD.left + axis;
  const x = (i: number) => left + (points.length === 1 ? 0.5 : i / (points.length - 1)) * (width - left - PAD.right);
  const y = (v: number) => PAD.top + (1 - (v - low) / (high - low)) * (HEIGHT - PAD.top - PAD.bottom);
  const line = points.map((p, i) => `${i ? "L" : "M"}${x(i)},${y(p.value)}`).join("");
  const every = Math.max(1, Math.ceil(points.length / Math.max(2, Math.floor(width / 90))));
  const move = (delta: number) => setActive((i) => Math.min(points.length - 1, Math.max(0, (i ?? points.length - 1) + delta)));

  return (
    <div
      ref={ref}
      className="df-chart"
      role="img"
      aria-label={`${title}. ${points.map((p) => `${p.label} : ${format(p.value)}`).join(", ")}`}
      tabIndex={0}
      onPointerMove={(e) => {
        const box = e.currentTarget.getBoundingClientRect();
        const ratio = (e.clientX - box.left - left) / (width - left - PAD.right);
        setActive(Math.min(points.length - 1, Math.max(0, Math.round(ratio * (points.length - 1)))));
      }}
      onPointerLeave={() => setActive(null)}
      onBlur={() => setActive(null)}
      onKeyDown={(e) => {
        if (e.key === "ArrowRight") move(1);
        if (e.key === "ArrowLeft") move(-1);
      }}
      style={{ minHeight: HEIGHT }}
    >
      {width > 0 && (
        <svg viewBox={`0 0 ${width} ${HEIGHT}`} aria-hidden>
          <defs>
            <linearGradient id={fill} x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stopColor={color} stopOpacity="0.22" />
              <stop offset="1" stopColor={color} stopOpacity="0" />
            </linearGradient>
          </defs>
          {scale.map((t) => (
            <g key={t}>
              <line x1={left} x2={width - PAD.right} y1={y(t)} y2={y(t)} className="df-chart__grid" />
              <text x={left - 10} y={y(t) + 4} textAnchor="end" className="df-chart__axis">
                {compact(t)}
              </text>
            </g>
          ))}
          {points.map(
            (p, i) =>
              i % every === 0 && (
                <text key={i} x={x(i)} y={HEIGHT - 6} textAnchor={i === 0 && points.length > 1 ? "start" : i === points.length - 1 && i > 0 ? "end" : "middle"} className="df-chart__axis">
                  {p.label}
                </text>
              )
          )}
          <path d={`${line}L${x(points.length - 1)},${y(Math.max(0, low))}L${x(0)},${y(Math.max(0, low))}Z`} fill={`url(#${fill})`} />
          <path d={line} pathLength={1} fill="none" stroke={color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" className="df-chart__line" />
          {active !== null && <line x1={x(active)} x2={x(active)} y1={PAD.top} y2={HEIGHT - PAD.bottom} stroke="var(--df-line-strong)" />}
          <circle cx={x(active ?? points.length - 1)} cy={y(points[active ?? points.length - 1].value)} r={5} fill={color} stroke="var(--df-card)" strokeWidth={2} />
        </svg>
      )}
      {active !== null && width > 0 && (
        <div className="df-chart__tip" style={{ left: Math.min(Math.max(x(active), 70), width - 70), transform: "translateX(-50%)" }}>
          <span className="df-small block">{points[active].label}</span>
          <b>{format(points[active].value)}</b>
        </div>
      )}
    </div>
  );
}

const compact = (value: number) => number(value, { notation: "compact", maximumFractionDigits: 1 });

export interface Share {
  label: string;
  value: number;
  color: string;
}

/** Répartition d'un total : une barre, puis chaque part avec son montant et son pourcentage. */
export function ShareBar({ parts, format }: { parts: Share[]; format: (value: number) => string }) {
  const total = parts.reduce((sum, p) => sum + Math.max(0, p.value), 0);
  return (
    <div className="flex flex-col gap-5">
      <div className="df-bar !h-3" aria-hidden>
        {parts.map((p) => p.value > 0 && <span key={p.label} style={{ width: `${(p.value / total) * 100}%`, "--c": p.color } as React.CSSProperties} />)}
      </div>
      <ul className="flex flex-col gap-3">
        {parts.map((p) => (
          <li key={p.label} className="flex items-center gap-3 text-[0.9375rem]">
            <i className="w-2.5 h-2.5 rounded-full shrink-0" style={{ background: p.color }} />
            <span className="flex-1">{p.label}</span>
            <b>{format(p.value)}</b>
            <span className="df-small w-12 text-right">{total ? Math.round((Math.max(0, p.value) / total) * 100) : 0} %</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Classement : une barre par ligne, la plus longue en premier. */
export function BarRows({ rows, format = number }: { rows: { key: string; label: React.ReactNode; value: number }[]; format?: (value: number) => string }) {
  const max = Math.max(1, ...rows.map((r) => r.value));
  return (
    <ul className="df-rows">
      {rows.map((r) => (
        <li key={r.key}>
          <span className="df-row__top">
            <span className="min-w-0 truncate">{r.label}</span> <span className="whitespace-nowrap">{format(r.value)}</span>
          </span>
          <span className="df-bar">
            <span style={{ width: `${(r.value / max) * 100}%` }} />
          </span>
        </li>
      ))}
    </ul>
  );
}
