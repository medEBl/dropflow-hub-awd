"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { ArrowLeft, ArrowRight, Eye, EyeOff, FlaskConical, Globe, Inbox, KeyRound, ListOrdered, Power, RefreshCw, ScrollText, Send, ShieldX, X } from "lucide-react";
import {
  M2Error,
  SAMPLE_PRESETS,
  buildSample,
  m2,
  recallSecret,
  sendWebhook,
  signBase64,
  type IntegrationLog,
  type OrderStatus,
  type ReceivedOrder,
  type ReceivedOrderDetail,
  type Shop,
  type SyncResult,
  type WebhookResponse,
} from "@/lib/m2";
import { CountUp, RollLabel, SplitHeading, reduced, useEnter, useFlipPill, useIntro } from "./motion";
import { Timeline } from "./GlobalLogs";
import JsonView from "./JsonView";
import OrderJourney from "./OrderJourney";
import {
  ArrowChip,
  CopyButton,
  EmptyState,
  ErrorBanner,
  PlatformBadge,
  STATUS_META,
  SearchInput,
  Skeleton,
  Spinner,
  StatusBadge,
  StatusBar,
  Toast,
  dateTime,
  money,
  timeAgo,
  useEscape,
  type ToastMsg,
} from "./ui";

type Tab = "orders" | "logs" | "test";
type Filter = OrderStatus | "ALL";
const FILTERS: { id: Filter; label: string }[] = [
  { id: "ALL", label: "Toutes" },
  { id: "RECEIVED", label: "Reçues" },
  { id: "IMPORTED", label: "Importées" },
  { id: "REJECTED", label: "Refusées" },
  { id: "QUARANTINED", label: "Quarantaine" },
];

export default function ShopDetail({ shopId }: { shopId: string }) {
  const [shop, setShop] = useState<Shop | null>(null);
  const [orders, setOrders] = useState<ReceivedOrder[]>([]);
  const [logs, setLogs] = useState<IntegrationLog[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>("orders");
  const [filter, setFilter] = useState<Filter>("ALL");
  const [query, setQuery] = useState("");
  const [openOrder, setOpenOrder] = useState<string | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const [syncing, setSyncing] = useState(false);
  const closeToast = useCallback(() => setToast(null), []);
  const root = useEnter<HTMLDivElement>();
  const tabsRef = useFlipPill<HTMLDivElement>([tab, shop === null]);

  // Lien « Envoyer une commande test » de l'accueil : ouvre l'onglet de test et y amène la page.
  const activity = useRef<HTMLDivElement>(null);
  const loaded = shop !== null;
  useEffect(() => {
    if (!loaded || new URLSearchParams(window.location.search).get("tab") !== "test") return;
    setTab("test");
    const timer = setTimeout(() => activity.current?.scrollIntoView({ behavior: reduced() ? "auto" : "smooth" }), 400);
    return () => clearTimeout(timer);
  }, [loaded]);

  const load = useCallback(async () => {
    try {
      const [s, o, l] = await Promise.all([
        m2<Shop>(`integrations/shops/${shopId}`),
        m2<ReceivedOrder[]>(`integrations/shops/${shopId}/orders`),
        m2<IntegrationLog[]>(`integrations/shops/${shopId}/logs`),
      ]);
      setShop(s);
      setOrders(o);
      setLogs(l);
      setError(null);
    } catch (e) {
      setError(e instanceof M2Error ? e.message : "Erreur inattendue");
    }
  }, [shopId]);

  useEffect(() => {
    load();
    const timer = setInterval(load, 3000);
    return () => clearInterval(timer);
  }, [load]);

  const counts = useMemo(() => {
    const c: Record<Filter, number> = { ALL: orders.length, RECEIVED: 0, IMPORTED: 0, REJECTED: 0, QUARANTINED: 0 };
    orders.forEach((o) => (c[o.status] += 1));
    return c;
  }, [orders]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return orders.filter(
      (o) =>
        (filter === "ALL" || o.status === filter) &&
        (!q ||
          o.externalOrderId.toLowerCase().includes(q) ||
          (o.normalized?.customerName ?? "").toLowerCase().includes(q) ||
          (o.normalized?.shippingCity ?? "").toLowerCase().includes(q))
    );
  }, [orders, filter, query]);

  async function toggleActive() {
    if (!shop) return;
    try {
      setShop(await m2<Shop>(`integrations/shops/${shop.id}`, { method: "PATCH", body: JSON.stringify({ active: !shop.active }) }));
      setToast(
        shop.active
          ? { kind: "info", text: "Boutique désactivée : ses webhooks seront refusés (409)." }
          : { kind: "success", text: "Boutique réactivée." }
      );
    } catch (e) {
      setToast({ kind: "error", text: e instanceof M2Error ? e.message : "Erreur inattendue" });
    }
  }

  async function sync() {
    setSyncing(true);
    try {
      const result = await m2<SyncResult>(`integrations/shops/${shopId}/sync`, { method: "POST" });
      setToast(
        result.replayed === 0
          ? { kind: "info", text: "Rien à rejouer : aucune commande en quarantaine." }
          : { kind: "success", text: `${result.replayed} commande(s) renvoyée(s) pour import.` }
      );
      load();
    } catch (e) {
      setToast({ kind: "error", text: e instanceof M2Error ? e.message : "Erreur inattendue" });
    } finally {
      setSyncing(false);
    }
  }

  if (error && !shop) {
    return (
      <div className="flex flex-col gap-[1.5em]">
        <BackLink />
        <ErrorBanner message={error} onRetry={load} />
      </div>
    );
  }
  if (!shop) {
    return (
      <div className="flex flex-col gap-[1em]">
        <BackLink />
        <Skeleton className="h-[16em]" />
        <Skeleton className="h-[10em]" />
        <Skeleton className="h-[20em]" />
      </div>
    );
  }

  const TABS = [
    { id: "orders", label: "Commandes", icon: ListOrdered, count: orders.length },
    { id: "logs", label: "Journal", icon: ScrollText, count: logs.length },
    { id: "test", label: "Tester un webhook", icon: FlaskConical, count: null },
  ] as const;

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <div className="flex flex-col gap-[2em] pt-[1em]">
        <BackLink />
        <header className="flex flex-col lg:flex-row lg:items-end justify-between gap-[2em]">
          <div className="flex flex-col gap-[1.25em] min-w-0">
            <div data-reveal className="flex items-center gap-[0.5em] flex-wrap">
              <PlatformBadge platform={shop.platform} />
              <span className={`df-pill ${shop.active ? "is--imported is--live" : "is--neutral"}`}>
                <span className="df-pill__dot" />
                {shop.active ? "Active" : "Désactivée"}
              </span>
              <span className="df-small df-mono flex items-center gap-[0.375em] pl-[0.25em]">
                <Globe className="w-[1em] h-[1em]" strokeWidth={1.5} />
                {shop.domain}
              </span>
            </div>
            <SplitHeading text={shop.name} className="df-h-xl break-words" />
            <p data-reveal className="df-small">
              Connectée le {dateTime(shop.createdAt).slice(0, 5)}
            </p>
          </div>
          <div data-reveal className="flex flex-wrap gap-[0.5em] shrink-0">
            <button onClick={sync} disabled={syncing} className="df-btn is--warn" title="Rejoue les commandes en quarantaine (M1 était indisponible)">
              <RefreshCw className={`df-btn__icon ${syncing ? "animate-spin" : ""}`} strokeWidth={1.75} />
              <RollLabel>Synchroniser</RollLabel>
              {counts.QUARANTINED > 0 && <span className="relative z-[1] df-mono text-[0.75em] px-[0.5em] rounded-[0.25em] bg-[var(--df-amber-soft)]">{counts.QUARANTINED}</span>}
            </button>
            <button onClick={toggleActive} className="df-btn is--ghost">
              <Power className="df-btn__icon" strokeWidth={1.75} />
              <RollLabel>{shop.active ? "Désactiver" : "Réactiver"}</RollLabel>
            </button>
          </div>
        </header>
      </div>

      <section className="grid grid-cols-2 lg:grid-cols-4 gap-[0.75em]">
        {(["RECEIVED", "IMPORTED", "REJECTED", "QUARANTINED"] as OrderStatus[]).map((s) => {
          const featured = s === "IMPORTED";
          return (
            <button
              key={s}
              data-reveal
              onClick={() => {
                setTab("orders");
                setFilter(s);
              }}
              className={`df-card is--link text-left p-[1.5em] flex flex-col gap-[1.5em] ${featured ? "is--deep" : ""}`}
            >
              <div className="flex items-center justify-between w-full">
                <span className="df-eyebrow" style={featured ? { color: "var(--df-muted)" } : undefined}>
                  {STATUS_META[s].label}
                </span>
                <span className="w-[0.625em] h-[0.625em] rounded-full" style={{ background: STATUS_META[s].color }} />
              </div>
              <span className="text-[3.5em] leading-[0.9] tracking-[-0.06em] font-medium tabular-nums">
                <CountUp value={counts[s]} />
              </span>
            </button>
          );
        })}
        <div data-reveal className="col-span-2 lg:col-span-4 pt-[0.25em]">
          <StatusBar counts={counts} />
        </div>
      </section>

      <WebhookConfig shop={shop} />

      <div ref={activity} className="flex flex-col gap-[1.5em] scroll-mt-[6em]">
        <div data-reveal className="flex flex-col sm:flex-row sm:items-end justify-between gap-[1em] pb-[1.25em] border-b border-[var(--df-line)]">
          <h2 className="df-h-l">Activité</h2>
          <div ref={tabsRef} className="df-seg is--light w-fit max-w-full overflow-x-auto" role="tablist">
            <span data-flip-bg className="df-seg__bg" />
            {TABS.map(({ id, label, icon: Icon, count }) => (
              <button
                key={id}
                role="tab"
                aria-selected={tab === id}
                data-flip-item
                data-flip-active={tab === id ? "" : undefined}
                onClick={() => setTab(id)}
                className="df-seg__item"
              >
                <span className="df-seg__label">
                  <Icon className="w-[1em] h-[1em]" strokeWidth={1.5} />
                  {label}
                  {count !== null && <span className="df-seg__count">{count}</span>}
                </span>
              </button>
            ))}
          </div>
        </div>

        {tab === "orders" && (
          <OrdersTab
            orders={visible}
            counts={counts}
            filter={filter}
            setFilter={setFilter}
            query={query}
            setQuery={setQuery}
            onOpen={setOpenOrder}
            onTest={() => setTab("test")}
          />
        )}
        {tab === "logs" && <Timeline logs={logs} />}
        {tab === "test" && <WebhookTester shop={shop} onSent={load} onOpenOrders={() => setTab("orders")} />}
      </div>

      {openOrder && <OrderDrawer orderId={openOrder} onClose={() => setOpenOrder(null)} />}

      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}

function BackLink() {
  return (
    <Link href="/integrations" className="df-btn is--ghost is--small w-fit">
      <ArrowLeft className="df-btn__icon" strokeWidth={1.75} />
      <RollLabel>Toutes les boutiques</RollLabel>
    </Link>
  );
}

function WebhookConfig({ shop }: { shop: Shop }) {
  const [secret, setSecret] = useState("");
  const [reveal, setReveal] = useState(false);
  useEffect(() => setSecret(recallSecret(shop.id)), [shop.id]);

  return (
    <section data-reveal className="df-card p-[2em] grid grid-cols-1 lg:grid-cols-[18em_1fr] gap-[2em]">
      <div className="flex flex-col gap-[0.75em]">
        <span className="df-eyebrow is--sky">Configuration</span>
        <h2 className="df-h-m">Webhook</h2>
        <p className="df-small">
          À renseigner dans l&apos;administration {shop.platform === "SHOPIFY" ? "Shopify" : "WooCommerce"} (événement « commande créée »).
        </p>
      </div>
      <div className="flex flex-col gap-[1.25em] min-w-0">
        <ConfigRow label="URL du webhook" value={shop.webhookUrl} />
        <ConfigRow label="En-tête de signature (HMAC-SHA256, Base64)" value={shop.signatureHeader} />
        <div>
          <div className="df-label flex items-center gap-[0.375em]">
            <KeyRound className="w-[1.1em] h-[1.1em]" />
            Secret de signature
          </div>
          {secret ? (
            <div className="flex items-center gap-[0.5em]">
              <code className="df-code">{reveal ? secret : "•".repeat(Math.min(secret.length, 40))}</code>
              <button onClick={() => setReveal(!reveal)} className="df-iconbtn shrink-0" aria-label={reveal ? "Masquer" : "Afficher"}>
                {reveal ? <EyeOff className="w-[1em] h-[1em]" /> : <Eye className="w-[1em] h-[1em]" />}
              </button>
              <CopyButton value={secret} />
            </div>
          ) : (
            <p className="df-small">
              M2 n&apos;affiche le secret qu&apos;à la connexion de la boutique et ne le renvoie plus. Il n&apos;est pas mémorisé ici : saisissez-le dans l&apos;onglet
              « Tester un webhook » si vous l&apos;avez gardé.
            </p>
          )}
        </div>
      </div>
    </section>
  );
}

function ConfigRow({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <div className="df-label">{label}</div>
      <div className="flex items-center gap-[0.5em]">
        <code className="df-code" title={value}>
          {value}
        </code>
        <CopyButton value={value} />
      </div>
    </div>
  );
}

function OrdersTab({
  orders,
  counts,
  filter,
  setFilter,
  query,
  setQuery,
  onOpen,
  onTest,
}: {
  orders: ReceivedOrder[];
  counts: Record<Filter, number>;
  filter: Filter;
  setFilter: (f: Filter) => void;
  query: string;
  setQuery: (q: string) => void;
  onOpen: (id: string) => void;
  onTest: () => void;
}) {
  const chips = useFlipPill<HTMLDivElement>([filter]);
  return (
    <div className="flex flex-col gap-[1em]">
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-[0.75em]">
        <div ref={chips} className="df-seg is--light w-fit max-w-full overflow-x-auto">
          <span data-flip-bg className="df-seg__bg" />
          {FILTERS.map(({ id, label }) => (
            <button
              key={id}
              data-flip-item
              data-flip-active={filter === id ? "" : undefined}
              aria-pressed={filter === id}
              onClick={() => setFilter(id)}
              className="df-seg__item"
              style={filter === id ? { opacity: 1 } : undefined}
            >
              <span className="df-seg__label">
                {id !== "ALL" && <span className="w-[0.5em] h-[0.5em] rounded-full" style={{ background: STATUS_META[id].color }} />}
                {label}
                <span className="df-seg__count">{counts[id]}</span>
              </span>
            </button>
          ))}
        </div>
        <SearchInput value={query} onChange={setQuery} placeholder="N° de commande, client, ville…" />
      </div>

      <div className="df-card overflow-hidden">
        {orders.length === 0 ? (
          <EmptyState
            icon={Inbox}
            title={filter !== "ALL" || query ? "Aucune commande ne correspond" : "Aucune commande pour le moment"}
            hint={filter !== "ALL" || query ? "Changez le filtre ou la recherche." : "Envoyez un webhook de test pour voir une commande arriver en direct."}
            action={
              filter === "ALL" && !query ? (
                <button onClick={onTest} className="df-btn is--primary">
                  <FlaskConical className="df-btn__icon" />
                  <RollLabel>Tester un webhook</RollLabel>
                </button>
              ) : undefined
            }
          />
        ) : (
          <div className="overflow-x-auto df-scroll">
            <table className="df-table">
              <thead>
                <tr>
                  <th>Commande</th>
                  <th>Statut</th>
                  <th>Client</th>
                  <th style={{ textAlign: "right" }}>Total</th>
                  <th>Reçue</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {orders.map((order) => (
                  <tr
                    key={order.id}
                    data-reveal
                    tabIndex={0}
                    onClick={() => onOpen(order.id)}
                    onKeyDown={(e) => e.key === "Enter" && onOpen(order.id)}
                    className="is--click"
                  >
                    <td className="df-mono text-[0.875em]">{order.externalOrderId}</td>
                    <td>
                      <StatusBadge status={order.status} />
                      {order.failureReason && (
                        <div className="df-small mt-[0.5em] max-w-[22em] truncate" title={order.failureReason}>
                          {order.failureReason}
                        </div>
                      )}
                    </td>
                    <td>
                      {order.normalized ? (
                        <>
                          <div>{order.normalized.customerName ?? "—"}</div>
                          <div className="df-small">{order.normalized.shippingCity ?? ""}</div>
                        </>
                      ) : (
                        <span className="text-[var(--df-muted)]">—</span>
                      )}
                    </td>
                    <td className="text-right tabular-nums font-medium whitespace-nowrap">
                      {order.normalized ? money(order.normalized.totalAmount, order.normalized.currency) : "—"}
                    </td>
                    <td className="df-small whitespace-nowrap" title={dateTime(order.receivedAt)}>
                      {timeAgo(order.receivedAt)}
                    </td>
                    <td className="text-right">
                      <span className="df-table__go inline-block">
                        <ArrowChip />
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}

function OrderDrawer({ orderId, onClose }: { orderId: string; onClose: () => void }) {
  const [detail, setDetail] = useState<ReceivedOrderDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEscape(onClose);

  useEffect(() => {
    m2<ReceivedOrderDetail>(`integrations/orders/${orderId}`)
      .then(setDetail)
      .catch((e) => setError(e instanceof M2Error ? e.message : "Erreur inattendue"));
  }, [orderId]);

  const order = detail?.order;
  const n = order?.normalized;
  const panel = useIntro<HTMLElement>({ x: "3em", autoAlpha: 0, duration: 0.6 });

  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <aside ref={panel} role="dialog" aria-modal="true" className="df-drawer df-scroll">
        <div className="sticky top-0 z-10 bg-[var(--df-card)] flex items-start justify-between gap-[1em] p-[1.75em_1.75em_1.25em] border-b border-[var(--df-line)]">
          <div className="flex flex-col items-start gap-[0.75em]">
            <span className="df-eyebrow is--sky">Commande</span>
            <h2 className="df-h-m df-mono" style={{ letterSpacing: "-0.02em" }}>
              {order?.externalOrderId ?? "…"}
            </h2>
            {order && <StatusBadge status={order.status} />}
          </div>
          <button onClick={onClose} className="df-iconbtn" aria-label="Fermer (Échap)">
            <X className="w-[1em] h-[1em]" />
          </button>
        </div>

        <div className="p-[1.75em] flex flex-col gap-[2em]">
          {error && <ErrorBanner message={error} />}
          {!detail && !error && <Spinner />}
          {order && (
            <>
              <OrderJourney status={order.status} />

              {order.failureReason && (
                <div className="p-[1em] rounded-[0.5em] text-[0.9375em]" style={{ background: "var(--df-coral-soft)", color: "var(--df-coral)" }}>
                  <div className="df-label" style={{ color: "var(--df-coral)" }}>
                    Motif
                  </div>
                  {order.failureReason}
                </div>
              )}

              <dl className="grid grid-cols-2 gap-px rounded-[0.5em] overflow-hidden border border-[var(--df-line)] bg-[var(--df-line)]">
                <Info label="Reçue le" value={dateTime(order.receivedAt)} />
                <Info label="Traitée le" value={dateTime(order.processedAt)} />
                <Info label="Tentatives d'import" value={String(order.attempts)} />
                <Info label="Identifiant M2" value={order.id.slice(0, 8) + "…"} mono />
              </dl>

              {n ? (
                <>
                  <section>
                    <h3 className="df-label">Commande normalisée (envoyée à M3)</h3>
                    <dl className="grid grid-cols-2 gap-px rounded-[0.5em] overflow-hidden border border-[var(--df-line)] bg-[var(--df-line)]">
                      <Info label="Client" value={n.customerName ?? "—"} />
                      <Info label="Téléphone" value={n.customerPhone ?? "—"} mono />
                      <Info label="E-mail" value={n.customerEmail ?? "—"} />
                      <Info label="Ville" value={n.shippingCity ?? "—"} />
                      <div className="col-span-2">
                        <Info label="Adresse" value={n.shippingAddress ?? "—"} />
                      </div>
                      <Info label="Total" value={money(n.totalAmount, n.currency)} strong />
                      <Info label="Paiement" value={n.cashOnDelivery ? "À la livraison (COD)" : "Déjà payée"} />
                    </dl>
                  </section>

                  <section>
                    <h3 className="df-label">Articles vérifiés auprès de M1</h3>
                    <div className="rounded-[0.5em] border border-[var(--df-line)] overflow-hidden">
                      <table className="df-table">
                        <thead>
                          <tr>
                            <th>SKU</th>
                            <th style={{ textAlign: "right" }}>Qté</th>
                            <th style={{ textAlign: "right" }}>Prix</th>
                          </tr>
                        </thead>
                        <tbody>
                          {n.lines.map((line) => (
                            <tr key={line.sku}>
                              <td>
                                <div className="df-mono text-[0.875em]">{line.sku}</div>
                                <div className="df-small">{line.title}</div>
                              </td>
                              <td className="text-right tabular-nums">{line.quantity}</td>
                              <td className="text-right tabular-nums whitespace-nowrap">{money(line.unitPrice, n.currency)}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </section>
                </>
              ) : (
                <p className="df-small">Pas de commande normalisée : l&apos;import n&apos;a pas abouti.</p>
              )}

              <section>
                <div className="flex items-center justify-between mb-[0.75em]">
                  <h3 className="df-label !mb-0">Payload brut reçu (JSONB)</h3>
                  <CopyButton value={JSON.stringify(detail.rawPayload, null, 2)} />
                </div>
                <JsonView value={detail.rawPayload} className="max-h-[32em]" />
              </section>
            </>
          )}
        </div>
      </aside>
    </>
  );
}

function Info({ label, value, mono = false, strong = false }: { label: string; value: string; mono?: boolean; strong?: boolean }) {
  return (
    <div className="bg-[var(--df-card)] px-[1em] py-[0.875em] h-full">
      <dt className="df-small">{label}</dt>
      <dd className={`mt-[0.25em] break-words ${mono ? "df-mono text-[0.8125em]" : "text-[0.9375em]"} ${strong ? "font-medium text-[1.125em]" : ""}`}>{value}</dd>
    </div>
  );
}

function WebhookTester({ shop, onSent, onOpenOrders }: { shop: Shop; onSent: () => void; onOpenOrders: () => void }) {
  const [preset, setPreset] = useState(SAMPLE_PRESETS[0].id);
  const [body, setBody] = useState(() => buildSample(shop.platform, SAMPLE_PRESETS[0].lines));
  const [secret, setSecret] = useState("");
  const [badSignature, setBadSignature] = useState(false);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<WebhookResponse | null>(null);

  const [tracked, setTracked] = useState<ReceivedOrder | null>(null);

  useEffect(() => setSecret(recallSecret(shop.id)), [shop.id]);

  // Webhook accepté : on suit la commande jusqu'à ce que M1 ait répondu (l'import est asynchrone).
  const rawOrderId = (result?.body as { rawOrderId?: string } | null)?.rawOrderId;
  useEffect(() => {
    setTracked(null);
    if (!rawOrderId) return;
    let timer: ReturnType<typeof setTimeout>;
    let alive = true;
    let tries = 0;
    const poll = async () => {
      const order = await m2<ReceivedOrderDetail>(`integrations/orders/${rawOrderId}`)
        .then((d) => d.order)
        .catch(() => null);
      if (!alive) return;
      if (order) setTracked(order);
      if ((!order || order.status === "RECEIVED") && ++tries < 40) timer = setTimeout(poll, 800);
      else onSent();
    };
    poll();
    return () => {
      alive = false;
      clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rawOrderId, result]);

  const jsonError = useMemo(() => {
    try {
      JSON.parse(body);
      return null;
    } catch (e) {
      return e instanceof Error ? e.message : "JSON invalide";
    }
  }, [body]);

  function choose(id: string) {
    setPreset(id);
    setBody(buildSample(shop.platform, SAMPLE_PRESETS.find((p) => p.id === id)!.lines));
    setResult(null);
  }

  async function send() {
    setBusy(true);
    setResult(null);
    try {
      const signature = badSignature ? await signBase64(body, "mauvais-secret") : await signBase64(body, secret);
      setResult(await sendWebhook(shop.id, body, shop.signatureHeader, signature));
      onSent();
    } catch (e) {
      setResult({ status: 0, body: { detail: e instanceof Error ? e.message : "Erreur inattendue" } });
    } finally {
      setBusy(false);
    }
  }

  const ok = result !== null && (result.status === 202 || result.status === 200);
  const tone = result === null ? null : ok ? { bg: "var(--df-aqua-soft)", fg: "#08753b" } : result.status === 0 ? { bg: "var(--df-coral-soft)", fg: "var(--df-coral)" } : { bg: "var(--df-amber-soft)", fg: "#7a5200" };

  return (
    <div className="grid grid-cols-1 xl:grid-cols-2 gap-[0.75em]">
      <section className="df-card p-[1.75em] flex flex-col gap-[1.5em]">
        <div className="flex flex-col gap-[0.75em]">
          <span className="df-eyebrow is--aqua">Simulateur</span>
          <h2 className="df-h-m">Webhook {shop.platform === "SHOPIFY" ? "Shopify" : "WooCommerce"}</h2>
          <p className="df-small">
            Le navigateur signe le corps en HMAC-SHA256 avec le secret de la boutique, puis l&apos;envoie à la Gateway exactement comme le ferait la plateforme.
          </p>
        </div>

        <div>
          <span className="df-label">Scénario</span>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-[0.5em]">
            {SAMPLE_PRESETS.map((p, i) => (
              <button key={p.id} onClick={() => choose(p.id)} aria-pressed={preset === p.id} className="df-choice flex flex-col gap-[0.375em]">
                <span className="df-mono text-[0.6875em] text-[var(--df-muted)]">{String(i + 1).padStart(2, "0")}</span>
                <span className="font-medium">{p.label}</span>
                <span className="df-small">{p.hint}</span>
              </button>
            ))}
          </div>
        </div>

        <div>
          <label htmlFor="secret" className="df-label">
            Secret de la boutique
          </label>
          <input
            id="secret"
            type="password"
            value={secret}
            onChange={(e) => setSecret(e.target.value)}
            placeholder="whsec_…"
            autoComplete="off"
            className="df-input df-mono"
          />
        </div>

        <label
          className="flex items-center gap-[0.75em] p-[1em] rounded-[0.5em] border cursor-pointer transition-colors"
          style={badSignature ? { background: "var(--df-coral-soft)", borderColor: "var(--df-coral-line)" } : { borderColor: "var(--df-line)" }}
        >
          <input type="checkbox" checked={badSignature} onChange={(e) => setBadSignature(e.target.checked)} className="w-[1em] h-[1em]" style={{ accentColor: "var(--df-coral)" }} />
          <ShieldX className="w-[1.125em] h-[1.125em] shrink-0" style={{ color: badSignature ? "var(--df-coral)" : "var(--df-muted)" }} />
          <span className="text-[0.9375em]">
            Envoyer avec une <strong className="font-medium" style={{ color: "var(--df-coral)" }}>mauvaise signature</strong>
            <span className="block df-small">M2 doit répondre 401 et journaliser le refus.</span>
          </span>
        </label>

        <button onClick={send} disabled={busy || !!jsonError || (!secret && !badSignature)} className="df-btn is--primary is--block">
          {busy ? <span className="w-[1em] h-[1em] rounded-full border-2 border-black/20 border-t-black animate-spin" /> : <Send className="df-btn__icon" strokeWidth={1.75} />}
          <RollLabel>{busy ? "Envoi…" : "Envoyer le webhook"}</RollLabel>
        </button>
        {!secret && !badSignature && <p className="df-small text-center -mt-[0.75em]">Saisissez le secret pour signer la requête.</p>}

        {result && tone && (
          <div className="rounded-[0.5em] overflow-hidden border border-[var(--df-line)]">
            <div className="flex items-center justify-between px-[1em] py-[0.75em]" style={{ background: tone.bg, color: tone.fg }}>
              <span className="df-eyebrow" style={{ color: tone.fg }}>
                Réponse de la Gateway
              </span>
              <span className="df-mono font-medium">HTTP {result.status || "erreur"}</span>
            </div>
            {tracked && (
              <div className="p-[1.5em_1em]">
                <OrderJourney status={tracked.status} />
                {tracked.failureReason && <p className="df-small text-center pt-[1em]">{tracked.failureReason}</p>}
              </div>
            )}
            <JsonView value={result.body} className="!rounded-none" />
            {ok && (
              <button onClick={onOpenOrders} className="df-btn is--ghost is--block" style={{ borderRadius: 0, border: 0, borderTop: "1px solid var(--df-line)" }}>
                <RollLabel>Voir la commande dans l&apos;onglet Commandes</RollLabel>
                <ArrowRight className="df-btn__icon" />
              </button>
            )}
          </div>
        )}
      </section>

      <section className="df-card is--deep p-[1.75em] flex flex-col gap-[1em]">
        <div className="flex items-center justify-between">
          <span className="df-eyebrow is--aqua" style={{ color: "var(--df-muted)" }}>
            Corps de la requête
          </span>
          <div className="flex items-center gap-[0.5em]">
            <span className="df-pill" style={jsonError ? { background: "var(--df-lit-coral)", color: "var(--df-n800)" } : { background: "var(--df-lit-aqua)", color: "var(--df-n800)" }}>
              {jsonError ? "JSON invalide" : "JSON valide"}
            </span>
            <button onClick={() => choose(preset)} className="df-btn is--ghost-dark is--small">
              <RefreshCw className="df-btn__icon" />
              <RollLabel>Nouvel identifiant</RollLabel>
            </button>
          </div>
        </div>
        <textarea
          value={body}
          onChange={(e) => setBody(e.target.value)}
          spellCheck={false}
          aria-invalid={!!jsonError}
          className="flex-1 w-full min-h-[30em] p-[1.25em] rounded-[0.5em] df-mono text-[0.8125em] leading-[1.6] resize-y df-scroll focus:outline-none"
          style={{
            background: "#1b1b1b",
            color: "#f2f0ed",
            border: `1px solid ${jsonError ? "var(--df-coral)" : "rgba(255, 255, 255, 0.14)"}`,
          }}
        />
        <p className="text-[0.8125em] text-[var(--df-muted)]">
          Renvoyer le même identifiant de commande donne un 200 « doublon » : M2 ne crée jamais deux fois la même commande.
        </p>
      </section>
    </div>
  );
}
