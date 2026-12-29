"use client";

import { Banknote, Landmark, PackageCheck, Percent } from "lucide-react";
import { ShareBar } from "@/components/ui/charts";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Skeleton, StatCard, timeAgo, tnd } from "@/components/ui/kit";
import { PersonName } from "@/components/ui/people";
import { isoDay, m5 } from "@/lib/m5";
import { Head } from "./OrdersOverview";

/** Finance : les 30 derniers jours et les virements qui attendent une décision. */
export default function FinanceOverview() {
  const { data, error, reload } = useLoad(
    async () => {
      const today = new Date();
      const from = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 29);
      const [report, waiting] = await Promise.all([m5.report(isoDay(from), isoDay(today)), m5.payouts("REQUESTED")]);
      return { report, waiting };
    },
    { every: 15000 }
  );
  if (error && !data) return <ErrorBanner message={error} onRetry={reload} />;
  if (!data) return <Skeleton className="h-96" />;
  const { report, waiting } = data;
  return (
    <>
      <div className="df-stats">
        <StatCard label="Ventes livrées" value={report.totalSales} decimals={2} suffix=" TND" icon={Banknote} hint="30 derniers jours" />
        <StatCard label="Commandes payées" value={report.settledOrders} icon={PackageCheck} color="var(--df-aqua)" hint="30 derniers jours" />
        <StatCard label="Commission" value={report.totalCommission} decimals={2} suffix=" TND" icon={Percent} color="var(--df-sky)" hint="30 derniers jours" />
        <StatCard label="Virements à décider" value={waiting.reduce((sum, p) => sum + p.amount, 0)} decimals={2} suffix=" TND" icon={Landmark} color="var(--df-amber)" />
      </div>
      <div className="grid xl:grid-cols-2 gap-6 items-start">
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Partage des ventes</h2>
          <ShareBar
            format={tnd}
            parts={[
              { label: "Fournisseurs", value: report.totalSupplierShare, color: "var(--df-chart-1)" },
              { label: "Vendeurs", value: report.netProfit, color: "var(--df-chart-3)" },
              { label: "Commission de la plateforme", value: report.totalCommission, color: "var(--df-chart-4)" },
            ]}
          />
        </section>
        <section data-reveal className="df-card overflow-hidden">
          <Head title="Virements à décider" href="/finance" />
          {waiting.length === 0 ? (
            <EmptyState icon={Landmark} title="Aucun virement en attente" />
          ) : (
            <ul>
              {waiting.slice(0, 5).map((p) => (
                <li key={p.id} className="flex items-center justify-between gap-4 px-6 py-4 border-t border-[var(--df-line)]">
                  <span>
                    <b className="block">
                      <PersonName id={p.merchantId} />
                    </b>
                    <span className="df-small">{timeAgo(p.requestedAt)}</span>
                  </span>
                  <b>{tnd(p.amount)}</b>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </>
  );
}
