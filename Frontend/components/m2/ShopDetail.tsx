"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { CheckCircle2, Clock, Inbox, PackageCheck, PauseCircle, Pencil, PlayCircle, RefreshCw, Send, Trash2, XCircle } from "lucide-react";
import { ProductPicker, useCatalog, type Picked } from "@/components/m1/catalog";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import {
  ConfirmDialog,
  dateTime,
  Dialog,
  EmptyState,
  ErrorBanner,
  Field,
  Live,
  messageOf,
  money,
  Modal,
  Note,
  PageHeader,
  Pill,
  plural,
  rowLink,
  SearchInput,
  Segments,
  Skeleton,
  Spinner,
  StatCard,
  Steps,
  timeAgo,
  Toast,
  type ToastMsg,
} from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { variantLabel } from "@/components/m1/ui";
import { reasonText, recallSecret, rememberSecret, sendTestOrder, shops, STATUS_META, STATUSES, type OrderStatus, type ReceivedOrder, type Shop } from "@/lib/m2";
import { hasRole, type CurrentUser } from "@/lib/roles";
import { LogList } from "./GlobalLogs";
import { countByStatus, PlatformBadge, ShopAvatar, StatusBadge } from "./ui";

const ICON: Record<OrderStatus, typeof Clock> = { IMPORTED: CheckCircle2, RECEIVED: Clock, QUARANTINED: PauseCircle, REJECTED: XCircle };

/** Une boutique : ses commandes en direct, son activité, la commande d'essai et la mise en pause. */
export default function ShopDetail({ id, user }: { id: string; user: CurrentUser }) {
  const canManage = hasRole(user.roles, "MERCHANT", "ADMIN");
  const { data, error, reload } = useLoad(
    async () => {
      const [shop, orders, logs] = await Promise.all([shops.get(id), shops.orders(id), shops.logs(id)]);
      return { shop, orders, logs };
    },
    { key: id, every: 4000 }
  );
  const [tab, setTab] = useState<"orders" | "logs">("orders");
  const [filter, setFilter] = useState<OrderStatus | "ALL">("ALL");
  const [query, setQuery] = useState("");
  const [opened, setOpened] = useState<ReceivedOrder | null>(null);
  const [testing, setTesting] = useState(false);
  const [pausing, setPausing] = useState(false);
  const [editing, setEditing] = useState(false);
  const [removing, setRemoving] = useState(false);
  const router = useRouter();
  const remove = useSubmit(() => shops.remove(id), () => router.push("/integrations"));
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);
  const root = useEnter<HTMLDivElement>();

  const run = async (action: () => Promise<ToastMsg>) => {
    setBusy(true);
    try {
      setToast(await action());
      await reload();
    } catch (e) {
      setToast({ kind: "error", text: messageOf(e) });
    } finally {
      setBusy(false);
    }
  };
  const setActive = (active: boolean) =>
    run(async () => {
      await shops.setActive(id, active);
      setPausing(false);
      return active ? { kind: "success", text: "La boutique est de nouveau active" } : { kind: "info", text: "Boutique en pause : ses nouvelles commandes ne sont plus reçues" };
    });
  const retry = () =>
    run(async () => {
      const n = await shops.retry(id);
      return n ? { kind: "success", text: `${plural(n, "commande relancée", "commandes relancées")}` } : { kind: "info", text: "Aucune commande en attente" };
    });

  if (error && !data) return <ErrorBanner message={error} onRetry={reload} />;
  if (!data) return <Skeleton className="h-[28rem]" />;

  const { shop, orders, logs } = data;
  const counts = countByStatus(orders);
  const q = query.trim().toLowerCase();
  const visible = orders.filter(
    (o) => (filter === "ALL" || o.status === filter) && (!q || [o.externalOrderId, o.normalized?.customerName, o.normalized?.shippingCity].some((v) => v?.toLowerCase().includes(q)))
  );

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        title={
          <span className="flex items-center gap-4">
            <ShopAvatar name={shop.name} platform={shop.platform} /> {shop.name}
          </span>
        }
        actions={
          canManage && (
            <>
              {counts.QUARANTINED > 0 && (
                <button type="button" onClick={retry} disabled={busy} className="df-btn">
                  <RefreshCw className={`df-btn__icon ${busy ? "animate-spin" : ""}`} /> Relancer {plural(counts.QUARANTINED, "commande")}
                </button>
              )}
              <button type="button" onClick={() => setEditing(true)} className="df-btn">
                <Pencil className="df-btn__icon" /> Modifier
              </button>
              {orders.length === 0 && (
                <button type="button" onClick={() => setRemoving(true)} className="df-btn is--warn">
                  <Trash2 className="df-btn__icon" /> Supprimer
                </button>
              )}
              <button type="button" onClick={() => (shop.active ? setPausing(true) : setActive(true))} disabled={busy} className="df-btn">
                {shop.active ? <PauseCircle className="df-btn__icon" /> : <PlayCircle className="df-btn__icon" />} {shop.active ? "Mettre en pause" : "Réactiver"}
              </button>
              <button type="button" onClick={() => setTesting(true)} disabled={!shop.active} className="df-btn is--primary">
                <Send className="df-btn__icon" /> Commande d&apos;essai
              </button>
            </>
          )
        }
      >
        <div className="flex flex-wrap items-center gap-2 pt-1">
          <PlatformBadge platform={shop.platform} />
          <Pill meta={shop.active ? { label: "Active", pill: "is--imported" } : { label: "En pause", pill: "is--neutral" }} live={shop.active} />
          <span className="df-small">
            {shop.domain}, reliée le {dateTime(shop.createdAt)}
          </span>
        </div>
      </PageHeader>

      <div className="df-stats">
        {STATUSES.map((s) => (
          <StatCard
            key={s}
            label={STATUS_META[s].label}
            value={counts[s]}
            icon={ICON[s]}
            color={STATUS_META[s].color}
            active={tab === "orders" && filter === s}
            onClick={() => {
              setTab("orders");
              setFilter(filter === s ? "ALL" : s);
            }}
          />
        ))}
      </div>

      <div className="df-toolbar">
        <Segments
          label="Affichage"
          value={tab}
          onChange={setTab}
          options={[
            { id: "orders", label: "Commandes", count: orders.length },
            { id: "logs", label: "Activité", count: logs.length },
          ]}
        />
        {tab === "orders" ? <SearchInput value={query} onChange={setQuery} placeholder="N° de commande, client, ville" /> : <Live />}
      </div>

      <section className="df-card overflow-hidden">
        {tab === "logs" ? (
          <LogList logs={logs} />
        ) : visible.length === 0 ? (
          <EmptyState
            icon={Inbox}
            title={orders.length ? "Aucune commande ne correspond" : "Aucune commande pour l'instant"}
            hint={orders.length ? "Changez la recherche ou le statut." : "Envoyez une commande d'essai pour la voir arriver en direct."}
          />
        ) : (
          <div className="overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Commande</th>
                  <th>Statut</th>
                  <th>Client</th>
                  <th>Total</th>
                  <th>Reçue</th>
                </tr>
              </thead>
              <tbody>
                {visible.map((o) => (
                  <tr key={o.id} {...rowLink(() => setOpened(o))}>
                    <td className="font-bold">{o.externalOrderId}</td>
                    <td data-label="Statut">
                      <StatusBadge status={o.status} />
                      {o.failureReason && <p className="df-small mt-1 max-w-[20rem] truncate">{reasonText(o.failureReason)}</p>}
                    </td>
                    <td data-label="Client">
                      {o.normalized?.customerName ?? "—"}
                      {o.normalized?.shippingCity && <p className="df-small">{o.normalized.shippingCity}</p>}
                    </td>
                    <td data-label="Total" className="font-bold">{money(o.normalized?.totalAmount, o.normalized?.currency)}</td>
                    <td data-label="Reçue" className="text-[var(--df-muted)]">{timeAgo(o.receivedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {opened && <OrderDialog order={orders.find((o) => o.id === opened.id) ?? opened} onClose={() => setOpened(null)} />}
      {testing && (
        <TestDialog
          shop={shop}
          onClose={() => setTesting(false)}
          onSent={() => {
            setTesting(false);
            setTab("orders");
            setFilter("ALL");
            setToast({ kind: "success", text: "Commande envoyée : elle apparaît dans la liste" });
            reload();
          }}
        />
      )}
      {editing && (
        <EditDialog
          shop={shop}
          onClose={() => setEditing(false)}
          onDone={() => {
            setEditing(false);
            setToast({ kind: "success", text: "Boutique modifiée" });
            reload();
          }}
        />
      )}
      {removing && (
        <ConfirmDialog
          title={`Supprimer ${shop.name} ?`}
          body={remove.error ?? "Cette boutique n'a reçu aucune commande. Elle disparaîtra définitivement."}
          confirmLabel="Supprimer"
          tone="warn"
          busy={remove.busy}
          onConfirm={remove.submit}
          onClose={() => setRemoving(false)}
        />
      )}
      {pausing && (
        <ConfirmDialog
          title={`Mettre ${shop.name} en pause ?`}
          body="Les nouvelles commandes de cette boutique ne seront plus reçues. Vous pourrez la réactiver à tout moment."
          confirmLabel="Mettre en pause"
          tone="warn"
          busy={busy}
          onConfirm={() => setActive(false)}
          onClose={() => setPausing(false)}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

function EditDialog({ shop, onClose, onDone }: { shop: Shop; onClose: () => void; onDone: () => void }) {
  const [name, setName] = useState(shop.name);
  const [domain, setDomain] = useState(shop.domain);
  const { busy, error, submit } = useSubmit(() => shops.update(shop.id, { name: name.trim(), domain: domain.trim() }), onDone);
  return (
    <Modal title="Modifier la boutique" subtitle="Le lien et la clé de sécurité ne changent pas." submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label="Nom de la boutique" id="edit-shop-name">
        <input id="edit-shop-name" required autoFocus maxLength={120} value={name} onChange={(e) => setName(e.target.value)} className="df-input" />
      </Field>
      <Field label="Adresse de la boutique" id="edit-shop-domain">
        <input id="edit-shop-domain" required value={domain} onChange={(e) => setDomain(e.target.value)} className="df-input" autoCapitalize="none" spellCheck={false} />
      </Field>
    </Modal>
  );
}

/** Où en est une commande reçue, et ce qu'elle contient. */
function OrderDialog({ order, onClose }: { order: ReceivedOrder; onClose: () => void }) {
  const o = order.normalized;
  const refused = order.status === "REJECTED";
  const waiting = order.status === "QUARANTINED";
  return (
    <Dialog title={`Commande ${order.externalOrderId}`} subtitle={`Reçue le ${dateTime(order.receivedAt)}`} wide onClose={onClose}>
      <Steps
        current={order.status === "IMPORTED" ? 2 : 1}
        done={order.status === "IMPORTED"}
        color={STATUS_META[order.status].color}
        steps={[
          { key: "in", label: "Reçue", icon: Inbox },
          { key: "stock", label: refused ? "Refusée" : waiting ? "En attente" : "Stock vérifié", icon: refused ? XCircle : PackageCheck },
          { key: "ready", label: "Prête à confirmer", icon: CheckCircle2 },
        ]}
      />
      {order.failureReason && <Note tone="warn">{reasonText(order.failureReason)}.</Note>}
      {!o && order.status === "RECEIVED" && <Spinner label="Vérification en cours" />}
      {o && (
        <>
          <dl className="df-kv">
            <dt>Client</dt>
            <dd>{o.customerName ?? "—"}</dd>
            <dt>Téléphone</dt>
            <dd>{o.customerPhone ?? "—"}</dd>
            <dt>Adresse</dt>
            <dd>{[o.shippingAddress, o.shippingCity].filter(Boolean).join(", ") || "—"}</dd>
            <dt>Paiement</dt>
            <dd>{o.cashOnDelivery ? "À la livraison" : "Déjà payée"}</dd>
          </dl>
          <div className="rounded-2xl border border-[var(--df-line)] overflow-x-auto">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Article</th>
                  <th>Quantité</th>
                  <th className="!text-right">Prix</th>
                </tr>
              </thead>
              <tbody>
                {o.lines.map((line, i) => (
                  <tr key={i}>
                    <td>
                      <b>{line.title ?? line.sku}</b>
                      <p className="df-small">{line.sku}</p>
                    </td>
                    <td data-label="Quantité">{line.quantity}</td>
                    <td data-label="Prix" className="text-right">{money(line.unitPrice, o.currency)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="flex justify-between items-baseline">
            <span className="df-p">Total</span> <b className="text-xl">{money(o.totalAmount, o.currency)}</b>
          </p>
        </>
      )}
    </Dialog>
  );
}

/** Vérifier que la boutique est bien reliée : une vraie commande, comme si un client venait d'acheter. */
function TestDialog({ shop, onClose, onSent }: { shop: Shop; onClose: () => void; onSent: () => void }) {
  const catalog = useCatalog();
  const saved = recallSecret(shop.id);
  const [key, setKey] = useState(saved);
  const [editKey, setEditKey] = useState(!saved);
  const [picked, setPicked] = useState<Picked | null>(null);
  const [quantity, setQuantity] = useState(1);
  const { busy, error, submit } = useSubmit(async () => {
    if (!picked) throw new Error("Choisissez un produit.");
    const variant = picked.product.variants.find((v) => v.sku === picked.sku)!;
    await sendTestOrder(shop, { sku: picked.sku, title: `${picked.product.name}, ${variantLabel(variant)}`, quantity, price: Math.ceil(variant.wholesalePrice * 1.8) }, key.trim());
    rememberSecret(shop.id, key.trim());
  }, onSent);
  return (
    <Modal title="Envoyer une commande d'essai" subtitle="Elle suit le même chemin qu'une vraie commande et arrive dans vos commandes à confirmer." submitLabel="Envoyer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      {catalog === undefined && <Spinner />}
      {catalog === null && <Note tone="warn">Le catalogue ne répond pas pour le moment. Réessayez dans un instant.</Note>}
      {catalog && (
        <>
          <ProductPicker id="test" catalog={catalog} value={picked} onChange={setPicked} />
          <Field label="Quantité" id="test-qty">
            <input id="test-qty" type="number" required min={1} max={100} value={quantity} onChange={(e) => setQuantity(Number(e.target.value))} className="df-input" />
          </Field>
        </>
      )}
      {editKey ? (
        <Field label="Clé de sécurité de la boutique" id="test-key" hint="Celle affichée quand vous avez relié la boutique.">
          <input id="test-key" type="password" required autoComplete="off" value={key} onChange={(e) => setKey(e.target.value)} className="df-input" />
        </Field>
      ) : (
        <p className="df-small flex flex-wrap items-center gap-2">
          <CheckCircle2 className="w-4 h-4" style={{ color: "var(--df-aqua)" }} /> Clé de sécurité déjà connue.
          <button type="button" className="df-textlink !text-sm" onClick={() => setEditKey(true)}>
            <Pencil className="w-3.5 h-3.5" /> Changer
          </button>
        </p>
      )}
    </Modal>
  );
}
