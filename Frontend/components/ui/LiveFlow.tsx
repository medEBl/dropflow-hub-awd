"use client";

import Link from "next/link";
import type { LucideIcon } from "lucide-react";
import { CountUp } from "./motion";

export interface Stop {
  label: string;
  icon: LucideIcon;
  /** null : en cours de chargement. */
  count: number | null;
  color?: string;
  href?: string;
}

/** Le parcours d'une commande, en direct : une étape par nœud, des points qui circulent tant qu'il y a de l'activité. */
export default function LiveFlow({ stops, label }: { stops: Stop[]; label: string }) {
  return (
    <div className="df-flow" role="list" aria-label={label}>
      {stops.map(({ label: name, icon: Icon, count, color, href }, i) => {
        const body = (
          <>
            <span className="df-flow__node">
              <Icon />
            </span>
            <span className="df-flow__count">{count === null ? "–" : <CountUp value={count} />}</span>
            <span className="df-flow__name">{name}</span>
          </>
        );
        const style = { "--c": color } as React.CSSProperties;
        return (
          <div key={name} role="listitem" className="relative">
            {href ? (
              <Link href={href} className="df-flow__stop" style={style}>
                {body}
              </Link>
            ) : (
              <div className="df-flow__stop" style={style}>
                {body}
              </div>
            )}
            {i < stops.length - 1 && (
              <span className="df-flow__pipe" aria-hidden>
                {!!count && (
                  <>
                    <i />
                    <i />
                  </>
                )}
              </span>
            )}
          </div>
        );
      })}
    </div>
  );
}
