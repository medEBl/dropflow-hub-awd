import { auth } from "@/auth";
import { redirect } from "next/navigation";
import Link from "next/link";
import { JetBrains_Mono, Montserrat } from "next/font/google";
import { FlaskConical, LogOut, UserRound } from "lucide-react";
import SupportDock from "@/components/m7/SupportDock";
import { FlowGlyph, ShellEffects } from "@/components/m2/motion";
import { can } from "@/lib/m7";
import "@/app/integrations/flow.css";
import "@/app/exchanges/m6.css";

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

const sans = Montserrat({ subsets: ["latin"], weight: ["400", "500", "600", "700", "800"], variable: "--font-df-sans", display: "swap" });
const mono = JetBrains_Mono({ subsets: ["latin"], weight: ["400", "500"], variable: "--font-df-mono", display: "swap" });

/** M7 — cadre commun de /support et /events : même thème que les espaces M2 et M6 (classes df-* et m6-*). */
export default async function SupportShell({ home, children }: { home: string; children: React.ReactNode }) {
  const session = AUTH_DISABLED ? null : await auth();
  if (!AUTH_DISABLED && !session?.user) {
    redirect(`/login?callbackUrl=${encodeURIComponent(home)}`);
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
        <Link href={home} className="df-header__brand" title="Support">
          <span className="df-header__logo">
            <FlowGlyph />
          </span>
          <span>
            <span className="df-header__name">DropFlow</span>
            <span className="df-header__sub">M7 · Support &amp; Journal</span>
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
          <span className="df-eyebrow">M1 · M2 · M3 · M4 · M5 · M6 → RabbitMQ → journal M7</span>
          <span className="df-small df-mono">dropflow.events.topic</span>
        </div>
      </footer>
      <SupportDock showEvents={AUTH_DISABLED || can.events(roles)} />
    </div>
  );
}
