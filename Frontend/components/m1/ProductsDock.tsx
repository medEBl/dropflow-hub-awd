"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState } from "react";
import { Boxes, Database, House, PackageSearch, Rabbit, ShieldCheck } from "lucide-react";

type Item = { href: string; label: string; icon: typeof House; tone: string; external?: boolean; match?: (p: string) => boolean };

const ITEMS: (Item | "sep")[] = [
  { href: "/dashboard", label: "Accueil", icon: House, tone: "is--light", match: (p: string) => p === "/dashboard" },
  { href: "/products", label: "Produits & Stock", icon: PackageSearch, tone: "is--accent", match: (p: string) => p.startsWith("/products") },
  "sep",
  { href: "http://localhost:8081/swagger-ui.html", label: "Swagger M1", icon: Boxes, tone: "is--green", external: true },
  { href: "http://localhost:8180/admin/master/console/#/dropflow", label: "Keycloak", icon: ShieldCheck, tone: "is--dark", external: true },
  { href: "http://localhost:8761", label: "Eureka", icon: Database, tone: "is--blue", external: true },
  { href: "http://localhost:15672", label: "RabbitMQ", icon: Rabbit, tone: "is--light", external: true },
];

/** Barre de raccourcis de l'espace M1, mêmes classes df-dock que les barres de M2 et M6. */
export default function ProductsDock() {
  const pathname = usePathname();
  const [hover, setHover] = useState<number | null>(null);
  const sizeClass = (i: number) => {
    if (hover === null) return "";
    const d = Math.abs(i - hover);
    return d === 0 ? "is--hover" : d === 1 ? "is--close" : d === 2 ? "is--far" : "";
  };

  let idx = -1;
  return (
    <nav className="df-dock" aria-label="Raccourcis">
      <ul className="df-dock__bar" onMouseLeave={() => setHover(null)}>
        {ITEMS.map((item, k) => {
          if (item === "sep") return <li key={`sep-${k}`} className="df-dock__sep" aria-hidden />;
          const i = ++idx;
          const { href, label, icon: Icon, tone, external, match } = item;
          const active = match?.(pathname) ?? false;
          const tile = (
            <span className={`df-dock__tile ${tone}`}>
              <Icon strokeWidth={1.75} />
            </span>
          );
          return (
            <li key={href} className={`df-dock__item ${sizeClass(i)}`} onMouseEnter={() => setHover(i)}>
              {external ? (
                <a href={href} target="_blank" rel="noreferrer" className="df-dock__link" aria-label={label}>
                  {tile}
                </a>
              ) : (
                <Link href={href} className="df-dock__link" aria-label={label} aria-current={active ? "page" : undefined}>
                  {tile}
                </Link>
              )}
              <span className="df-dock__tooltip" aria-hidden>{label}</span>
              {active && <span className="df-dock__dot" aria-hidden />}
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
