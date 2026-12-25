import { auth } from "@/auth";
import { redirect } from "next/navigation";
import Link from "next/link";
import { JetBrains_Mono, Montserrat } from "next/font/google";
import { LogOut, ShieldAlert, UserRound } from "lucide-react";
import ProductsDock from "@/components/m1/ProductsDock";
import { FlowGlyph, ShellEffects } from "@/components/m2/motion";
import "../integrations/flow.css";
import "./products.css";

export const dynamic = "force-dynamic";

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

const sans = Montserrat({ subsets: ["latin"], weight: ["400", "500", "600", "700", "800"], variable: "--font-df-sans", display: "swap" });
const mono = JetBrains_Mono({ subsets: ["latin"], weight: ["400", "500"], variable: "--font-df-mono", display: "swap" });

/** M1 — Produits & Stock : même thème que les espaces M2 et M6 (classes df-*), navigation propre à M1. */
export default async function ProductsLayout({ children }: { children: React.ReactNode }) {
  const session = AUTH_DISABLED ? null : await auth();
  if (!AUTH_DISABLED && !session?.user) {
    redirect("/login?callbackUrl=%2Fproducts");
  }
  const roles = (session?.roles as string[] | undefined) ?? [];

  return (
    <div className={`${sans.variable} ${mono.variable} df-shell`}>
      <ShellEffects />
      {AUTH_DISABLED && (
        <div className="relative z-[31] flex items-center justify-center gap-[0.5em] py-[0.5em] px-[1em] text-[0.75em] border-b border-[var(--df-line)] bg-[var(--df-deep)] text-[#9a9997]">
          <ShieldAlert className="w-[1.1em] h-[1.1em] text-[var(--df-coral)]" />
          <span className="df-mono uppercase tracking-[0.08em] text-[var(--df-coral)]">Connexion requise</span>
          <span>· M1 ne tourne jamais sans sécurité : relancez le front sans AUTH_DISABLED pour utiliser le catalogue</span>
        </div>
      )}

      <header className="df-header">
        <Link href="/products" className="df-header__brand" title="Produits & Stock">
          <span className="df-header__logo">
            <FlowGlyph />
          </span>
          <span>
            <span className="df-header__name">DropFlow</span>
            <span className="df-header__sub">M1 · Produits &amp; Stock</span>
          </span>
        </Link>

        <div className="df-header__right">
          {session?.user && (
            <span className="hidden md:inline-flex items-center gap-[0.5em] df-small">
              <UserRound className="w-[1em] h-[1em]" />
              {session.user.name ?? session.user.email}
              {roles.length > 0 && <span className="df-pill is--neutral">{roles.join(" · ")}</span>}
            </span>
          )}
          {session?.user && (
            <a href="/api/auth/logout" className="df-textlink hidden sm:inline" title="Déconnexion">
              <LogOut className="inline w-[1em] h-[1em] mr-[0.4em] -mt-[0.15em]" />
              Déconnexion
            </a>
          )}
        </div>
      </header>

      <main className="df-container flex-1 pt-[3.5em] pb-[10em]">{children}</main>

      <footer className="relative border-t border-[var(--df-line)] pb-[7em]">
        <div className="df-container flex flex-col sm:flex-row items-center justify-between gap-[0.75em] py-[1.75em]">
          <span className="df-eyebrow">Catalogue · réservation (M2, M3) · déduction à la commande (M3) → alerte stock bas sur RabbitMQ (M7)</span>
          <span className="df-small df-mono">dropflow.events.topic</span>
        </div>
      </footer>
      <ProductsDock />
    </div>
  );
}
