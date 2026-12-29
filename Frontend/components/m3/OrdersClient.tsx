"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { CheckCircle2, Flag, PhoneCall, PhoneForwarded, Plus, ShoppingBag, XCircle } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { useLoad } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Live, PageHeader, Pager, plural, rowLink, SearchInput, StatCard, TableSkeleton, timeAgo, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName } from "@/components/ui/people";
import { can, orders, STATUS_META, STATUSES, type Order, type OrderStatus } from "@/lib/m3";
import type { CurrentUser } from "@/lib/roles";
import CreateOrderDialog from "./CreateOrderDialog";
import { OrderStatusBadge, sourceLabel } from "./ui";

const PAGE_SIZE = 20;
const ICON: Record<OrderStatus, typeof Flag> = { PENDING_CALL: PhoneCall, TO_CALL_BACK: PhoneForwarded, CONFIRMED: CheckCircle2, CANCELLED: XCircle, CLOSED: Flag };
type SortKey = "createdAt" | "totalAmount";

const matches = (o: Order, q: string) =>
  [String(o.id), o.externalId, o.merchantId, o.customer?.fullName, o.customer?.phone, o.customer?.city, ...o.items.map((i) => i.variantSku)].some((v) => v?.toLowerCase().includes(q));

/** Toutes les commandes : un compteur par statut (un clic filtre), recherche, tri, puis la liste. */
export default function OrdersClient({ user }: { user: CurrentUser }) {
  const router = useRouter();
  const staff = can.allMerchants(user.roles);
  const { data, error, reload } = useLoad(() => orders.list(undefined, staff ? undefined : user.merchantId), { every: 10000 });
  const [status, setStatus] = useState<OrderStatus | "ALL">("ALL");
  const [query, setQuery] = useState("");
  const [sort, setSort] = useState<{ key: SortKey; asc: boolean }>({ key: "createdAt", asc: false });
  const [page, setPage] = useState(1);
  const [creating, setCreating] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);
  const root = useEnter<HTMLDivElement>();
  useEffect(() => setPage(1), [status, query]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    const value = (o: Order) => (sort.key === "createdAt" ? new Date(o.createdAt).getTime() : o.totalAmount);
    return (data ?? []).filter((o) => (status === "ALL" || o.status === status) && (!q || matches(o, q))).sort((a, b) => (value(a) - value(b)) * (sort.asc ? 1 : -1));
  }, [data, status, query, sort]);
  const pages = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const current = Math.min(page, pages);
  const shown = visible.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE);
  const known = useProducts(shown.map((o) => o.items[0]?.productId));
  const columns = staff ? 6 : 5;

  const sortHead = (key: SortKey, label: string) => (
    <th aria-sort={sort.key === key ? (sort.asc ? "ascending" : "descending") : "none"}>
      <button type="button" className="df-sort" onClick={() => setSort((s) => ({ key, asc: s.key === key ? !s.asc : false }))}>
        {label} <span aria-hidden>{sort.key === key ? (sort.asc ? "↑" : "↓") : "↕"}</span>
      </button>
    </th>
  );
  const create = (
    <button type="button" onClick={() => setCreating(true)} className="df-btn is--primary">
      <Plus className="df-btn__icon" /> Nouvelle commande
    </button>
  );

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={ShoppingBag}
        title={staff ? "Commandes" : "Mes commandes"}
        description="Chaque commande est confirmée par téléphone avant d'être préparée et livrée."
        actions={can.create(user.roles) ? create : undefined}
      />
      <div className="df-stats">
        {STATUSES.map((s) => (
          <StatCard
            key={s}
            label={STATUS_META[s].label}
            value={data && data.filter((o) => o.status === s).length}
            icon={ICON[s]}
            color={STATUS_META[s].color}
            active={status === s}
            onClick={() => setStatus(status === s ? "ALL" : s)}
          />
        ))}
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <SearchInput value={query} onChange={setQuery} placeholder="Client, téléphone, n° de commande" />
          <div className="flex items-center gap-4">
            {status !== "ALL" && (
              <button type="button" className="df-textlink" onClick={() => setStatus("ALL")}>
                Voir toutes les commandes
              </button>
            )}
            <Live />
          </div>
        </div>
        <div className="df-card overflow-hidden">
          {data && visible.length === 0 ? (
            <EmptyState
              icon={ShoppingBag}
              title={data.length ? "Aucune commande ne correspond" : "Aucune commande pour l'instant"}
              hint={data.length ? "Changez la recherche ou le statut." : "Les commandes de vos boutiques arriveront ici. Vous pouvez aussi en saisir une à la main."}
              action={!data.length && can.create(user.roles) ? create : undefined}
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="df-table">
                <thead>
                  <tr>
                    {sortHead("createdAt", "Commande")}
                    <th>Client</th>
                    <th>Articles</th>
                    <th>Statut</th>
                    {staff && <th>Vendeur</th>}
                    {sortHead("totalAmount", "Total")}
                  </tr>
                </thead>
                <tbody>
                  {!data && !error && <TableSkeleton columns={columns} />}
                  {shown.map((o) => (
                    <tr key={o.id} {...rowLink(() => router.push(`/orders/${o.id}`))}>
                      <td>
                        <b>#{o.id}</b>
                        <p className="df-small">
                          {timeAgo(o.createdAt)}, {sourceLabel(o.source)}
                        </p>
                      </td>
                      <td data-label="Client">
                        <b>{o.customer?.fullName ?? "—"}</b>
                        <p className="df-small">{[o.customer?.phone, o.customer?.city].filter(Boolean).join(", ")}</p>
                      </td>
                      <td data-label="Articles" className="max-w-[18rem]">
                        {o.items[0] ? <ItemName product={known.get(o.items[0].productId)} sku={o.items[0].variantSku} fallback={o.items[0].productId} /> : "—"}
                        {o.items.length > 1 && <p className="df-small mt-1">et {plural(o.items.length - 1, "autre article", "autres articles")}</p>}
                      </td>
                      <td data-label="Statut">
                        <OrderStatusBadge status={o.status} />
                      </td>
                      {staff && (
                        <td data-label="Vendeur">
                          <PersonName id={o.merchantId} />
                        </td>
                      )}
                      <td data-label="Total" className="font-bold">{tnd(o.totalAmount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {pages > 1 && <Pager page={current} pages={pages} total={plural(visible.length, "commande")} onPage={setPage} />}
        </div>
      </section>
      {creating && (
        <CreateOrderDialog
          ownMerchantId={staff ? undefined : user.merchantId}
          onClose={() => setCreating(false)}
          onCreated={(o) => {
            setCreating(false);
            setToast({ kind: "success", text: `Commande #${o.id} créée : le client va être appelé` });
            reload();
          }}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}
