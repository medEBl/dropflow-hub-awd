"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Banknote, CheckCircle2, PackageCheck, PackageOpen, PhoneCall, Rocket, ShoppingBag, Store, Truck } from "lucide-react";
import { EventList } from "@/components/m7/EventsClient";
import { OrderStatusBadge } from "@/components/m3/ui";
import { AreaChart, BarRows, type Point } from "@/components/ui/charts";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, rowLink, Segments, Skeleton, StatCard, timeAgo, tnd } from "@/components/ui/kit";
import LiveFlow, { type Stop } from "@/components/ui/LiveFlow";
import { can as canOrders, CALL_CENTER_ROLES, orders, type Order } from "@/lib/m3";
import { logistics, type Parcel, type ParcelStatus } from "@/lib/m4";
import { events } from "@/lib/m7";
import { hasRole, type CurrentUser } from "@/lib/roles";

const DAY = 86_400_000;
type Range = "7" | "30";

/** Date de début : minuit, il y a `days` jours (aujourd'hui compris). */
function since(days: number): number {
  const d = new Date();
  return new Date(d.getFullYear(), d.getMonth(), d.getDate() - days + 1).getTime();
}

/** Nombre de commandes reçues chaque jour, jours sans commande compris. */
function perDay(list: Order[], days: number): Point[] {
  const start = new Date(since(days));
  const counts = new Array<number>(days).fill(0);
  // Arrondi : un changement d'heure fait un jour de 23 ou 25 heures.
  const dayOf = (t: number) => {
    const d = new Date(t);
    return Math.round((new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime() - start.getTime()) / DAY);
  };
  for (const o of list) {
    const i = dayOf(new Date(o.createdAt).getTime());
    if (i >= 0 && i < days) counts[i] += 1;
  }
  return counts.map((value, i) => ({
    label: new Date(start.getFullYear(), start.getMonth(), start.getDate() + i).toLocaleDateString("fr-FR", { day: "numeric", month: "short" }),
    value,
  }));
}

function ranking(list: Order[], read: (o: Order) => [string, number][]) {
  const totals = new Map<string, number>();
  list.flatMap(read).forEach(([key, n]) => totals.set(key, (totals.get(key) ?? 0) + n));
  return Array.from(totals, ([key, value]) => ({ key, label: key, value }))
    .sort((a, b) => b.value - a.value)
    .slice(0, 5);
}

const percent = (part: number, total: number) => (total ? (part / total) * 100 : 0);

/** Commandes et livraisons : le parcours en direct, les chiffres de la période, puis ce qui vient d'arriver. */
export default function OrdersOverview({ user }: { user: CurrentUser }) {
  const router = useRouter();
  const admin = hasRole(user.roles, "ADMIN");
  const merchant = canOrders.allMerchants(user.roles) ? undefined : user.merchantId;
  const { data, error, reload } = useLoad(() => orders.list("ALL", merchant), { every: 10000 });
  const parcels = useLoad(logistics.parcels, { every: 10000 }).data;
  const [range, setRange] = useState<Range>("7");
  const days = Number(range);

  const view = useMemo(() => {
    if (!data) return null;
    const start = since(days);
    const list = data.filter((o) => new Date(o.createdAt).getTime() >= start);
    const kept = list.filter((o) => o.status === "CONFIRMED" || o.status === "CLOSED").length;
    const refused = list.filter((o) => o.status === "CANCELLED").length;
    const delivered = list.filter((o) => o.status === "CLOSED");
    return {
      total: list.length,
      confirmed: percent(kept, kept + refused),
      delivered: delivered.length,
      sales: delivered.reduce((sum, o) => sum + o.totalAmount, 0),
      points: perDay(list, days),
      cities: ranking(list, (o) => (o.customer?.city ? [[o.customer.city, 1]] : [])),
      items: ranking(list, (o) => o.items.map((i) => [i.variantSku ?? i.productId, i.quantity])),
      recent: [...data].sort((a, b) => b.createdAt.localeCompare(a.createdAt)).slice(0, 6),
    };
  }, [data, days]);

  if (error && !data) return <ErrorBanner message={error} onRetry={reload} />;
  if (!view || !data) return <Skeleton className="h-96" />;
  if (data.length === 0 && merchant) return <FirstSteps />;

  return (
    <>
      <section data-reveal className="df-card p-6 flex flex-col gap-6">
        <h2 className="df-h-s">Où en sont les commandes</h2>
        <LiveFlow label="Parcours des commandes" stops={stops(data, parcels, user)} />
      </section>

      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <h2 className="df-h-m">Vos chiffres</h2>
          <Segments
            label="Période"
            value={range}
            onChange={setRange}
            options={[
              { id: "7", label: "7 jours" },
              { id: "30", label: "30 jours" },
            ]}
          />
        </div>
        <div className="df-stats">
          <StatCard label="Commandes reçues" value={view.total} icon={ShoppingBag} />
          <StatCard label="Taux de confirmation" value={view.confirmed} suffix=" %" icon={PhoneCall} color="var(--df-sky)" hint="Clients qui ont dit oui" />
          <StatCard label="Commandes livrées" value={view.delivered} icon={PackageCheck} color="var(--df-aqua)" />
          <StatCard label="Ventes livrées" value={view.sales} decimals={2} suffix=" TND" icon={Banknote} color="var(--df-amber)" />
        </div>
      </section>

      <div className="grid xl:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)] gap-6 items-start">
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Commandes par jour</h2>
          <AreaChart key={range} points={view.points} title="Commandes reçues par jour" format={(n) => `${n} commande${n > 1 ? "s" : ""}`} />
        </section>
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">{view.cities.length ? "Villes qui commandent le plus" : "Articles les plus vendus"}</h2>
          {view.total === 0 ? <p className="df-p">Aucune commande sur cette période.</p> : <BarRows rows={view.cities.length ? view.cities : view.items} />}
        </section>
      </div>

      <div className={`grid gap-6 items-start ${admin ? "xl:grid-cols-2" : ""}`}>
        <section data-reveal className="df-card overflow-hidden">
          <Head title="Dernières commandes" href="/orders" />
          {view.recent.length === 0 ? (
            <EmptyState icon={PackageOpen} title="Aucune commande" />
          ) : (
            <div className="overflow-x-auto">
              <table className="df-table">
                <tbody>
                  {view.recent.map((o) => (
                    <tr key={o.id} {...rowLink(() => router.push(`/orders/${o.id}`))}>
                      <td>
                        <b>{o.customer?.fullName ?? `Commande #${o.id}`}</b>
                        <p className="df-small">{timeAgo(o.createdAt)}</p>
                      </td>
                      <td>
                        <OrderStatusBadge status={o.status} />
                      </td>
                      <td className="text-right font-bold">{tnd(o.totalAmount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
        {admin && <LastEvents />}
      </div>
    </>
  );
}

function stops(list: Order[], parcels: Parcel[] | null, user: CurrentUser): Stop[] {
  const count = (...status: Order["status"][]) => list.filter((o) => status.includes(o.status)).length;
  const moving = (...status: ParcelStatus[]) => parcels && parcels.filter((p) => status.includes(p.status)).length;
  return [
    { label: "À confirmer", icon: PhoneCall, count: count("PENDING_CALL", "TO_CALL_BACK"), color: "var(--df-sky)", href: hasRole(user.roles, ...CALL_CENTER_ROLES) ? "/call-center" : "/orders" },
    { label: "Confirmées", icon: CheckCircle2, count: count("CONFIRMED"), color: "var(--df-accent)", href: "/orders" },
    { label: "En préparation", icon: PackageOpen, count: moving("TO_COLLECT", "COLLECTED", "PACKED"), color: "var(--df-amber)", href: "/logistics" },
    { label: "En route", icon: Truck, count: moving("IN_TRANSIT"), color: "var(--df-accent-2)", href: "/logistics" },
    { label: "Livrées", icon: PackageCheck, count: count("CLOSED"), color: "var(--df-aqua)", href: "/orders" },
  ];
}

export function Head({ title, href }: { title: string; href: string }) {
  return (
    <div className="flex items-center justify-between gap-4 p-6 pb-4">
      <h2 className="df-h-s">{title}</h2>
      <Link href={href} className="df-textlink">
        Tout voir
      </Link>
    </div>
  );
}

function LastEvents() {
  const { data, error, reload } = useLoad(() => events.list({ size: 6 }), { every: 5000 });
  return (
    <section data-reveal className="df-card overflow-hidden">
      <Head title="En ce moment" href="/events" />
      {error && !data ? (
        <div className="px-6 pb-6">
          <ErrorBanner message={error} onRetry={reload} />
        </div>
      ) : data ? (
        <EventList items={data.items.slice(0, 6)} />
      ) : (
        <Skeleton className="h-80 m-6 mt-0" />
      )}
    </section>
  );
}

/** Nouveau vendeur : trois étapes avant la première commande. */
function FirstSteps() {
  const steps = [
    { icon: ShoppingBag, title: "Choisissez vos produits", text: "Comparez les prix et calculez votre bénéfice.", href: "/products", action: "Voir les produits" },
    { icon: Store, title: "Connectez votre boutique", text: "Vos commandes Shopify ou WooCommerce arrivent toutes seules.", href: "/integrations", action: "Connecter une boutique" },
    { icon: Rocket, title: "Vendez", text: "Nous appelons vos clients, nous livrons, vous encaissez.", href: "/orders", action: "Créer une commande" },
  ];
  return (
    <section className="flex flex-col gap-4">
      <h2 className="df-h-m">Votre première vente en 3 étapes</h2>
      <div className="grid md:grid-cols-3 gap-5">
        {steps.map(({ icon: Icon, title, text, href, action }) => (
          <Link key={href} href={href} data-reveal className="df-card is--link p-6 flex flex-col gap-4">
            <span className="df-pageicon">
              <Icon />
            </span>
            <h3 className="df-h-s">{title}</h3>
            <p className="df-p flex-1">{text}</p>
            <span className="df-textlink">{action}</span>
          </Link>
        ))}
      </div>
    </section>
  );
}
