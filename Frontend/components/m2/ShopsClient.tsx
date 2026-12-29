"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { Globe, History, PackageCheck, PhoneCall, Plus, ShieldCheck, ShoppingBag, Store } from "lucide-react";
import LiveFlow from "@/components/ui/LiveFlow";
import { useLoad } from "@/components/ui/hooks";
import { ArrowChip, EmptyState, ErrorBanner, Live, PageHeader, Pill, plural, SearchInput, Segments, Skeleton, StatCard, timeAgo } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { shops, type Platform, type ReceivedOrder, type Shop } from "@/lib/m2";
import { hasRole, type CurrentUser } from "@/lib/roles";
import ConnectDialog from "./ConnectDialog";
import { countByStatus, PlatformBadge, ShopAvatar, StatusBar } from "./ui";

/** Montant importé dans la devise la plus fréquente : on n'additionne pas des devises différentes. */
function importedAmount(orders: ReceivedOrder[]) {
  const sums = new Map<string, { amount: number; n: number }>();
  orders.forEach(({ status, normalized }) => {
    if (status !== "IMPORTED" || normalized?.totalAmount == null) return;
    const sum = sums.get(normalized.currency ?? "TND") ?? { amount: 0, n: 0 };
    sums.set(normalized.currency ?? "TND", { amount: sum.amount + normalized.totalAmount, n: sum.n + 1 });
  });
  const [currency, { amount }] = Array.from(sums).sort((a, b) => b[1].n - a[1].n)[0] ?? ["TND", { amount: 0 }];
  return { currency, amount };
}

/** Boutiques reliées : le parcours des commandes en direct, puis une carte par boutique. */
export default function ShopsClient({ user }: { user: CurrentUser }) {
  const canConnect = hasRole(user.roles, "MERCHANT", "ADMIN");
  const [connecting, setConnecting] = useState(false);
  const [query, setQuery] = useState("");
  const [platform, setPlatform] = useState<Platform | "ALL">("ALL");
  const { data, error, reload } = useLoad(
    async () => {
      const list = await shops.list();
      const orders = await Promise.all(list.map((shop) => shops.orders(shop.id).catch(() => [] as ReceivedOrder[])));
      return list.map((shop, i) => ({ shop, orders: orders[i] }));
    },
    { every: 5000 }
  );

  const orders = useMemo(() => (data ?? []).flatMap((row) => row.orders), [data]);
  const totals = countByStatus(orders);
  const amount = importedAmount(orders);
  const q = query.trim().toLowerCase();
  const visible = (data ?? []).filter(({ shop }) => (platform === "ALL" || shop.platform === platform) && (!q || `${shop.name} ${shop.domain}`.toLowerCase().includes(q)));
  const count = (p: Platform) => data?.filter(({ shop }) => shop.platform === p).length;
  const root = useEnter<HTMLDivElement>();
  const connect = (
    <button type="button" onClick={() => setConnecting(true)} className="df-btn is--primary">
      <Plus className="df-btn__icon" /> Relier une boutique
    </button>
  );

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={Store}
        title={hasRole(user.roles, "MERCHANT") ? "Mes boutiques" : "Boutiques"}
        description="Les commandes de Shopify et WooCommerce arrivent ici toutes seules, prêtes à être confirmées."
        actions={
          <>
            <Link href="/integrations/logs" className="df-btn">
              <History className="df-btn__icon" /> Historique
            </Link>
            {canConnect && connect}
          </>
        }
      />
      {error && <ErrorBanner message={error} onRetry={reload} />}

      {(data === null || data.length > 0) && !(error && !data) && (
        <>
          <section data-reveal className="df-card p-6 flex flex-col gap-6">
            <div className="flex items-center justify-between gap-4">
              <h2 className="df-h-s">De votre boutique à la confirmation</h2>
              <Live />
            </div>
            <LiveFlow
              label="Parcours des commandes"
              stops={[
                { label: "Boutiques actives", icon: Store, count: data && data.filter(({ shop }) => shop.active).length },
                { label: "Commandes reçues", icon: ShoppingBag, count: data && orders.length, color: "var(--df-sky)" },
                { label: "Vérification du stock", icon: ShieldCheck, count: data && totals.RECEIVED + totals.QUARANTINED, color: "var(--df-amber)" },
                { label: "Prêtes à confirmer", icon: PhoneCall, count: data && totals.IMPORTED, color: "var(--df-aqua)", href: "/orders" },
              ]}
            />
          </section>
          <div className="df-stats">
            <StatCard label="Montant importé" value={data && Math.round(amount.amount)} suffix={` ${amount.currency}`} icon={ShoppingBag} />
            <StatCard label="Commandes acceptées" value={data && (orders.length ? Math.round((totals.IMPORTED / orders.length) * 100) : 0)} suffix=" %" icon={PackageCheck} color="var(--df-aqua)" />
            <StatCard label="Commandes refusées" value={data && totals.REJECTED} icon={ShieldCheck} color="var(--df-coral)" hint="Stock insuffisant ou article inconnu" />
          </div>
        </>
      )}

      {data && data.length > 0 && (
        <div className="df-toolbar">
          <SearchInput value={query} onChange={setQuery} placeholder="Nom ou adresse" />
          <Segments
            label="Plateforme"
            value={platform}
            onChange={setPlatform}
            options={[
              { id: "ALL", label: "Toutes", count: data.length },
              { id: "SHOPIFY", label: "Shopify", count: count("SHOPIFY") },
              { id: "WOOCOMMERCE", label: "WooCommerce", count: count("WOOCOMMERCE") },
            ]}
          />
        </div>
      )}

      {!data && !error && (
        <div className="grid md:grid-cols-2 xl:grid-cols-3 gap-4">
          {[0, 1, 2].map((i) => (
            <Skeleton key={i} className="h-56" />
          ))}
        </div>
      )}
      {data && visible.length === 0 && (
        <div className="df-card">
          {data.length === 0 ? (
            <EmptyState icon={Store} title="Reliez votre première boutique" hint="Deux minutes suffisent. Vos commandes Shopify ou WooCommerce arriveront ensuite ici sans rien faire." action={canConnect ? connect : undefined} />
          ) : (
            <EmptyState icon={Store} title="Aucune boutique ne correspond" hint="Changez la recherche ou la plateforme." />
          )}
        </div>
      )}
      <div className="grid md:grid-cols-2 xl:grid-cols-3 gap-4">
        {visible.map(({ shop, orders: list }) => (
          <ShopCard key={shop.id} shop={shop} orders={list} />
        ))}
      </div>

      {connecting && <ConnectDialog onClose={() => setConnecting(false)} onConnected={reload} />}
    </div>
  );
}

function ShopCard({ shop, orders }: { shop: Shop; orders: ReceivedOrder[] }) {
  const last = orders.map((o) => o.receivedAt).sort().at(-1);
  return (
    <Link href={`/integrations/shops/${shop.id}`} data-reveal className={`df-card is--link p-5 !flex flex-col gap-5 ${shop.active ? "" : "is--off"}`}>
      <div className="flex items-start gap-3.5">
        <ShopAvatar name={shop.name} platform={shop.platform} />
        <div className="min-w-0 flex-1">
          <h3 className="df-h-s truncate">{shop.name}</h3>
          <p className="df-small flex items-center gap-1.5">
            <Globe className="w-3.5 h-3.5 shrink-0" /> <span className="truncate">{shop.domain}</span>
          </p>
        </div>
        <ArrowChip />
      </div>
      <div className="flex flex-wrap gap-2">
        <PlatformBadge platform={shop.platform} />
        <Pill meta={shop.active ? { label: "Active", pill: "is--imported" } : { label: "En pause", pill: "is--neutral" }} />
      </div>
      <StatusBar counts={countByStatus(orders)} />
      <p className="df-small mt-auto">{last ? `${plural(orders.length, "commande")}, la dernière ${timeAgo(last)}` : "Aucune commande reçue pour l'instant"}</p>
    </Link>
  );
}
