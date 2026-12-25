import { auth } from "@/auth";
import { redirect } from "next/navigation";
import Link from "next/link";
import { JetBrains_Mono, Montserrat } from "next/font/google";
import { FlaskConical, LogOut, UserRound } from "lucide-react";
import ExchangesDock from "@/components/m6/ExchangesDock";
import { FlowGlyph, ShellEffects } from "@/components/m2/motion";
import "../integrations/flow.css";
import "./m6.css";

export const dynamic = "force-dynamic";

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

const sans = Montserrat({ subsets: ["latin"], weight: ["400", "500", "600", "700", "800"], variable: "--font-df-sans", display: "swap" });
const mono = JetBrains_Mono({ subsets: ["latin"], weight: ["400", "500"], variable: "--font-df-mono", display: "swap" });

/** M6 — Échanges & SAV : même thème que l'espace M2 (classes df-*), navigation propre à M6. */
export default async function ExchangesLayout({ children }: { children: React.ReactNode }) {
  const session = AUTH_DISABLED ? null : await auth();
  if (!AUTH_DISABLED && !session?.user) {
    redirect("/login?callbackUrl=%2Fexchanges");
  }
  const roles = (session?.roles as string[] | undefined) ?? [];

  return (
    <div className={`${sans.variable} ${mono.variable} df-shell`}>
      <ShellEffects />
      {AUTH_DISABLED && (
        <div className="relative z-[31] flex items-center justify-center gap-[0.5em] py-[0.5em] px-[1em] text-[0.75em] border-b border-[var(--df-line)] bg-[var(--df-deep)] text-[#9a9997]">
          <FlaskConical className="w-[1.1em] h-[1.1em] text-[var(--df-amber)]" />
          <span className="df-mono uppercase tracking-[0.08em] text-[var(--df-amber)]">Mode démonstration</span>
          <span>· Keycloak désactivé (AUTH_DISABLED=true), toutes les actions sont visibles</span>
        </div>
      )}

      <header className="df-header">
        <Link href="/exchanges" className="df-header__brand" title="Échanges">
          <span className="df-header__logo">
            <FlowGlyph />
          </span>
          <span>
            <span className="df-header__name">DropFlow</span>
            <span className="df-header__sub">M6 · Échanges &amp; SAV</span>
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
          <span className="df-eyebrow">Demande → M3 (commande) · M1 (stock) → inspection → décision → RabbitMQ</span>
          <span className="df-small df-mono">dropflow.events.topic</span>
        </div>
      </footer>
      <ExchangesDock />
    </div>
  );
}
