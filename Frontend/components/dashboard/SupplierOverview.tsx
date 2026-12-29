"use client";

import { useMemo } from "react";
import Link from "next/link";
import { AlertTriangle, Boxes, Coins, Package, Plus } from "lucide-react";
import { StockBadge } from "@/components/m1/ui";
import { AreaChart, BarRows, type Point } from "@/components/ui/charts";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Skeleton, StatCard, tnd } from "@/components/ui/kit";
import { products, productStockLevel, totalAvailable } from "@/lib/m1";
import { m5 } from "@/lib/m5";
import type { CurrentUser } from "@/lib/roles";
import { Head } from "./OrdersOverview";

/** Fournisseur : ses gains, ce qu'il a en stock et ce qu'il doit réapprovisionner. */
export default function SupplierOverview({ user }: { user: CurrentUser }) {
  const { data: page, error, reload } = useLoad(() => products.list({ supplierId: user.supplierId, size: 100 }), { every: 15000 });
  const wallet = useLoad(() => m5.wallet(user.supplierId), { every: 15000 });
  const history = useLoad(() => m5.history("supplier", user.supplierId), { every: 15000 }).data;
  const points = useMemo<Point[]>(() => {
    const byDay = new Map<string, number>();
    [...(history ?? [])].reverse().forEach((m) => {
      const day = new Date(m.createdAt).toLocaleDateString("fr-FR", { day: "numeric", month: "short" });
      byDay.set(day, (byDay.get(day) ?? 0) + m.amount);
    });
    return Array.from(byDay, ([label, value]) => ({ label, value })).slice(-30);
  }, [history]);

  if (error && !page) return <ErrorBanner message={error} onRetry={reload} />;
  if (!page) return <Skeleton className="h-96" />;
  const list = page.content;
  if (list.length === 0)
    return (
      <section data-reveal className="df-card">
        <EmptyState
          icon={Package}
          title="Ajoutez votre premier produit"
          hint="Une photo, un prix de gros, une quantité : les vendeurs le voient dès que vous le publiez."
          action={
            <Link href="/products" className="df-btn is--primary">
              <Plus className="df-btn__icon" /> Ajouter un produit
            </Link>
          }
        />
      </section>
    );
  const active = list.filter((p) => p.status === "ACTIVE");
  const short = active.filter((p) => ["low", "out"].includes(productStockLevel(p)));
  return (
    <>
      <div className="df-stats">
        <StatCard label="Total de vos gains" value={wallet.data ? wallet.data.totalEarnings : wallet.error ? null : 0} decimals={2} suffix=" TND" icon={Coins} color="var(--df-aqua)" />
        <StatCard label="Produits en vente" value={active.length} icon={Package} />
        <StatCard label="Articles disponibles" value={active.reduce((sum, p) => sum + totalAvailable(p), 0)} icon={Boxes} color="var(--df-sky)" />
        <StatCard label="À réapprovisionner" value={short.length} icon={AlertTriangle} color={short.length ? "var(--df-amber)" : undefined} />
      </div>
      <div className="grid xl:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)] gap-6 items-start">
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Vos gains par jour</h2>
          {points.length > 1 ? <AreaChart points={points} title="Gains par jour en dinars" format={tnd} /> : <p className="df-p">La courbe apparaîtra après vos premières livraisons.</p>}
        </section>
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Stock disponible par produit</h2>
          <BarRows
            rows={[...active]
              .map((p) => ({ key: p.id, label: p.name, value: totalAvailable(p) }))
              .sort((a, b) => b.value - a.value)
              .slice(0, 5)}
          />
        </section>
      </div>
      {short.length > 0 && (
        <section data-reveal className="df-card overflow-hidden">
          <Head title="À réapprovisionner" href="/products" />
          <ul>
            {short.slice(0, 6).map((p) => (
              <li key={p.id} className="border-t border-[var(--df-line)]">
                <Link href={`/products/${p.id}`} className="flex items-center justify-between gap-4 px-6 py-4 hover:bg-[var(--df-raised)]">
                  <b className="truncate">{p.name}</b>
                  <StockBadge level={productStockLevel(p)} />
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
