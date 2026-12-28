import { auth } from "@/auth";
import { redirect } from "next/navigation";
import Link from "next/link";
import { LogOut, UserRound } from "lucide-react";
import { FlowGlyph, ShellEffects } from "@/components/m2/motion";
import "../integrations/flow.css";

export const dynamic = "force-dynamic";

const FINANCE_ROLES = ["ADMIN", "MERCHANT", "ECOMMERCANT", "SUPPLIER", "FOURNISSEUR"];

export default async function FinanceLayout({ children }: { children: React.ReactNode }) {
  const session = await auth();
  if (!session?.user) redirect("/login?callbackUrl=%2Ffinance");

  const roles = session.roles ?? [];
  if (!roles.some((role) => FINANCE_ROLES.includes(role))) {
    redirect("/unauthorized?required=finance");
  }

  return (
    <div className="df-shell">
      <ShellEffects />
      <header className="df-header">
        <Link href="/finance" className="df-header__brand" title="Finances">
          <span className="df-header__logo"><FlowGlyph /></span>
          <span>
            <span className="df-header__name">DropFlow</span>
            <span className="df-header__sub">M5 · Finances</span>
          </span>
        </Link>
        <div className="df-header__right">
          <span className="hidden items-center gap-2 text-sm text-slate-300 md:inline-flex">
            <UserRound className="h-4 w-4" />
            {session.user.name ?? session.user.email}
            <span className="df-pill is--neutral">{roles.join(" · ")}</span>
          </span>
          <a href="/api/auth/logout" className="df-textlink hidden sm:inline" title="Déconnexion">
            <LogOut className="mr-1 inline h-4 w-4" /> Déconnexion
          </a>
        </div>
      </header>
      <main className="df-container flex-1 pb-24 pt-14">{children}</main>
      <footer className="border-t border-[var(--df-line)] py-6">
        <div className="df-container text-xs text-[var(--df-muted)]">Wallets · historiques · payouts · commissions plateforme</div>
      </footer>
    </div>
  );
}
