import { auth } from "@/auth";
import { redirect } from "next/navigation";
import Link from "next/link";
import { JetBrains_Mono, Montserrat } from "next/font/google";
import { FlaskConical, LogOut } from "lucide-react";
import SideMenu from "@/components/m2/SideMenu";
import Dock from "@/components/m2/Dock";
import LivePulse from "@/components/m2/LivePulse";
import Ticker from "@/components/m2/Ticker";
import { FlowGlyph, IntroLoader, ShellEffects } from "@/components/m2/motion";
import "./flow.css";

export const dynamic = "force-dynamic";

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

const sans = Montserrat({ subsets: ["latin"], weight: ["400", "500", "600", "700", "800"], variable: "--font-df-sans", display: "swap" });
const mono = JetBrains_Mono({ subsets: ["latin"], weight: ["400", "500"], variable: "--font-df-mono", display: "swap" });

/** M2 — Intégrations boutiques : mise en page commune (thème « Dock », police Montserrat). */
export default async function IntegrationsLayout({ children }: { children: React.ReactNode }) {
  const session = AUTH_DISABLED ? null : await auth();
  if (!AUTH_DISABLED && !session?.user) {
    redirect("/login?callbackUrl=%2Fintegrations");
  }

  return (
    <div className={`${sans.variable} ${mono.variable} df-shell`}>
      <IntroLoader />
      <ShellEffects />
      {AUTH_DISABLED && (
        <div className="relative z-[31] flex items-center justify-center gap-[0.5em] py-[0.5em] px-[1em] text-[0.75em] border-b border-[var(--df-line)] bg-[var(--df-deep)] text-[#9a9997]">
          <FlaskConical className="w-[1.1em] h-[1.1em] text-[var(--df-amber)]" />
          <span className="df-mono uppercase tracking-[0.08em] text-[var(--df-amber)]">Mode démonstration</span>
          <span className="hidden sm:inline">· Keycloak désactivé (AUTH_DISABLED=true), poste de développement uniquement</span>
        </div>
      )}

      <header className="df-header">
        <Link href="/integrations" className="df-header__brand" title="Intégrations">
          <span className="df-header__logo">
            <FlowGlyph />
          </span>
          <span>
            <span className="df-header__name">DropFlow</span>
            <span className="df-header__sub">M2 · Intégrations</span>
          </span>
        </Link>

        <div className="df-header__right">
          <span className="hidden sm:inline-flex"><LivePulse /></span>
          {session?.user && (
            <a href="/api/auth/logout" className="df-textlink hidden sm:inline" title="Déconnexion">
              <LogOut className="inline w-[1em] h-[1em] mr-[0.4em] -mt-[0.15em]" />
              Déconnexion
            </a>
          )}
          <SideMenu />
        </div>
      </header>
      <Ticker />

      <main className="df-container flex-1 pt-[2em] pb-[5em]">{children}</main>

      <footer className="relative border-t border-[var(--df-line)] pb-[7em]">
        <div className="df-container flex flex-col sm:flex-row items-center justify-between gap-[0.75em] py-[1.75em]">
          <span className="df-eyebrow">Shopify / WooCommerce → Gateway → M2 → M1 → RabbitMQ → M3</span>
          <span className="df-small df-mono">dropflow.events.topic</span>
        </div>
      </footer>
      <Dock />
    </div>
  );
}
