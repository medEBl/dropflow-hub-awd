"use client";

import { useEffect, useRef, useState } from "react";
import gsap from "gsap";
import { m2, type IntegrationLog } from "@/lib/m2";
import { reduced, setup } from "./motion";
import { LOG_META, timeAgo } from "./ui";

const DOT: Record<string, string> = {
  "is--imported": "var(--df-aqua)",
  "is--rejected": "var(--df-coral)",
  "is--quarantined": "var(--df-amber)",
  "is--received": "var(--df-sky)",
  "is--violet": "var(--df-sky)",
  "is--neutral": "var(--df-muted)",
};

/** Bandeau qui fait défiler en continu les derniers événements du journal (pause au survol). */
export default function Ticker() {
  const [logs, setLogs] = useState<IntegrationLog[]>([]);
  const track = useRef<HTMLDivElement>(null);
  const tween = useRef<gsap.core.Tween | null>(null);

  useEffect(() => {
    let alive = true;
    const load = () =>
      m2<IntegrationLog[]>("integrations/logs")
        .then((l) => alive && setLogs(l.slice(0, 14)))
        .catch(() => undefined);
    load();
    const timer = setInterval(load, 6000);
    return () => {
      alive = false;
      clearInterval(timer);
    };
  }, []);

  const signature = logs.map((l) => l.createdAt).join("|");
  useEffect(() => {
    setup();
    const el = track.current;
    if (!el || logs.length === 0 || reduced()) return;
    const progress = tween.current?.progress() ?? 0;
    tween.current?.kill();
    tween.current = gsap.fromTo(el, { xPercent: 0 }, { xPercent: -50, duration: logs.length * 4, ease: "none", repeat: -1 }).progress(progress);
    return () => {
      tween.current?.kill();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signature]);

  if (logs.length === 0) return null;
  const items = [...logs, ...logs];
  return (
    <div
      className="df-ticker"
      aria-label="Derniers événements"
      onMouseEnter={() => tween.current && gsap.to(tween.current, { timeScale: 0, duration: 0.6 })}
      onMouseLeave={() => tween.current && gsap.to(tween.current, { timeScale: 1, duration: 0.6 })}
    >
      <div ref={track} className="df-ticker__track">
        {items.map((log, i) => {
          const meta = LOG_META[log.type] ?? { label: log.type, pill: "is--neutral" };
          return (
            <span key={i} className="df-ticker__item" aria-hidden={i >= logs.length}>
              <span className="df-ticker__dot" style={{ color: DOT[meta.pill] }} />
              <b>{meta.label}</b>
              <span className="max-w-[28em] truncate">{log.message}</span>
              <span style={{ color: "var(--df-dim)" }}>{timeAgo(log.createdAt)}</span>
            </span>
          );
        })}
      </div>
    </div>
  );
}
