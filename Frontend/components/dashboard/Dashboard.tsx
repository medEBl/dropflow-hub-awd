"use client";

import { useContext } from "react";
import Link from "next/link";
import { ArrowRight, CheckCircle2, MessageCircle, Package, PhoneCall, Repeat2, Truck, Wallet, type LucideIcon } from "lucide-react";
import { Live, Skeleton } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { TasksContext } from "@/components/shell/useTasks";
import type { TaskKey } from "@/components/shell/nav";
import { can as canOrders } from "@/lib/m3";
import { STAFF_ROLES } from "@/lib/m5";
import { hasRole, type CurrentUser } from "@/lib/roles";
import FinanceOverview from "./FinanceOverview";
import OrdersOverview from "./OrdersOverview";
import SupplierOverview from "./SupplierOverview";

/** Accueil de l'espace connecté : ce qui attend l'utilisateur, puis la vue de son métier, en direct. */
export default function Dashboard({ user }: { user: CurrentUser }) {
  const root = useEnter<HTMLDivElement>();
  const today = new Date().toLocaleDateString("fr-FR", { weekday: "long", day: "numeric", month: "long" });
  return (
    <div ref={root} className="flex flex-col gap-7">
      <header className="flex flex-wrap items-end justify-between gap-4" data-reveal>
        <div className="flex flex-col gap-1">
          <p className="df-p first-letter:uppercase" suppressHydrationWarning>
            {today}
          </p>
          <h1 className="df-h-l">Bonjour {user.name.split(" ")[0]}</h1>
        </div>
        <Live />
      </header>
      <Todo />
      {canOrders.read(user.roles) && <OrdersOverview user={user} />}
      {hasRole(user.roles, "SUPPLIER") && <SupplierOverview user={user} />}
      {hasRole(user.roles, ...STAFF_ROLES) && !hasRole(user.roles, "ADMIN") && <FinanceOverview />}
    </div>
  );
}

const TASK_ICON: Record<TaskKey, LucideIcon> = { calls: PhoneCall, parcels: Truck, exchanges: Repeat2, payouts: Wallet, tickets: MessageCircle, stock: Package };

function Todo() {
  const tasks = useContext(TasksContext);
  if (!tasks) return <Skeleton className="h-16" />;
  const pending = tasks.filter((t) => t.count > 0);
  if (pending.length === 0)
    return (
      <p data-reveal className="df-card px-5 py-4 flex items-center gap-3 font-semibold">
        <CheckCircle2 className="w-5 h-5" style={{ color: "var(--df-aqua)" }} /> Tout est à jour, rien ne vous attend.
      </p>
    );
  return (
    <nav aria-label="À traiter" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
      {pending.map(({ key, href, label }) => {
        const Icon = TASK_ICON[key];
        return (
          <Link key={key} href={href} data-reveal className="df-card is--link px-5 py-4 flex items-center gap-4">
            <span className="df-stat__icon">
              <Icon />
            </span>
            <b className="flex-1">{label}</b>
            <ArrowRight className="w-5 h-5 text-[var(--df-muted)]" />
          </Link>
        );
      })}
    </nav>
  );
}
