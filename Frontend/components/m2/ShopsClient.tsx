"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { AlertTriangle, ArrowRight, CheckCircle2, Globe, KeyRound, Plus, Send, Store, X } from "lucide-react";
import {
  M2Error,
  m2,
  recallSecret,
  rememberSecret,
  type OrderStatus,
  type Platform,
  type ReceivedOrder,
  type Shop,
  type ShopConnected,
} from "@/lib/m2";
import FlowMap from "./FlowMap";
import { CountUp, RollLabel, useEnter, useFlipPill, useIntro } from "./motion";
import {
  ArrowChip,
  CopyButton,
  EmptyState,
  ErrorBanner,
  PageHeader,
  PlatformBadge,
  STATUSES,
  STATUS_META,
  SearchInput,
  ShopAvatar,
  Skeleton,
  StatusBar,
  timeAgo,
  useEscape,
} from "./ui";

type Counts = Record<OrderStatus, number>;
const EMPTY: Counts = { RECEIVED: 0, IMPORTED: 0, REJECTED: 0, QUARANTINED: 0 };

/** Montant des commandes importées, dans la devise la plus fréquente (on n'additionne pas des devises différentes). */
function importedRevenue(orders: ReceivedOrder[]): { amount: number; currency: string } {
  const byCurrency = new Map<string, { amount: number; n: number }>();
  orders.forEach((o) => {
    if (o.status !== "IMPORTED" || o.normalized?.totalAmount == null) return;
    const key = o.normalized.currency ?? "TND";
    const entry = byCurrency.get(key) ?? { amount: 0, n: 0 };
    byCurrency.set(key, { amount: entry.amount + o.normalized.totalAmount, n: entry.n + 1 });
  });
  const top = Array.from(byCurrency).sort((a, b) => b[1].n - a[1].n)[0];
  return top ? { amount: top[1].amount, currency: top[0] } : { amount: 0, currency: "TND" };
}

function countByStatus(orders: ReceivedOrder[]): Counts {
  const counts = { ...EMPTY };
  orders.forEach((o) => (counts[o.status] += 1));
  return counts;
}

export default function ShopsClient() {
  const [shops, setShops] = useState<Shop[] | null>(null);
  const [counts, setCounts] = useState<Record<string, Counts>>({});
  const [allOrders, setAllOrders] = useState<ReceivedOrder[]>([]);
  const [lastOrder, setLastOrder] = useState<Record<string, string | undefined>>({});
  const [error, setError] = useState<string | null>(null);
  const [showForm, setShowForm] = useState(false);
  const [created, setCreated] = useState<ShopConnected | null>(null);
  const [query, setQuery] = useState("");
  const [platform, setPlatform] = useState<Platform | "ALL">("ALL");

  const load = useCallback(async () => {
    try {
      const list = await m2<Shop[]>("integrations/shops");
      setShops(list);
      setError(null);
      const orders = await Promise.all(
        list.map((shop) => m2<ReceivedOrder[]>(`integrations/shops/${shop.id}/orders`).catch(() => [] as ReceivedOrder[]))
      );
      setAllOrders(orders.flat());
      setCounts(Object.fromEntries(list.map((shop, i) => [shop.id, countByStatus(orders[i])])));
      setLastOrder(Object.fromEntries(list.map((shop, i) => [shop.id, orders[i].map((o) => o.receivedAt).sort().at(-1)])));
    } catch (e) {
      setError(e instanceof M2Error ? e.message : "Erreur inattendue");
    }
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, 5000); // les commandes arrivent par webhook : on rafraîchit
    return () => clearInterval(timer);
  }, [load]);

  const totals = Object.values(counts).reduce(
    (acc, c) => ({
      RECEIVED: acc.RECEIVED + c.RECEIVED,
      IMPORTED: acc.IMPORTED + c.IMPORTED,
      REJECTED: acc.REJECTED + c.REJECTED,
      QUARANTINED: acc.QUARANTINED + c.QUARANTINED,
    }),
    EMPTY
  );
  const grandTotal = STATUSES.reduce((s, k) => s + totals[k], 0);
  const successRate = grandTotal === 0 ? 0 : Math.round((totals.IMPORTED / grandTotal) * 100);

  const revenue = useMemo(() => importedRevenue(allOrders), [allOrders]);
  const activeShops = (shops ?? []).filter((s) => s.active).length;
  // Le test signe la commande dans le navigateur : il faut une boutique dont cet onglet connaît encore le secret.
  const testable = (shops ?? []).find((s) => s.active && recallSecret(s.id));

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (shops ?? []).filter(
      (s) => (platform === "ALL" || s.platform === platform) && (!q || s.name.toLowerCase().includes(q) || s.domain.toLowerCase().includes(q))
    );
  }, [shops, query, platform]);

  const root = useEnter<HTMLDivElement>();
  const filters = useFlipPill<HTMLDivElement>([platform, shops === null]);
  const openForm = () => {
    setShowForm(true);
    setCreated(null);
  };

  return (
    <div ref={root} className="flex flex-col gap-[2.5em]">
      <PageHeader
        wide
        title="Boutiques connectées"
        description="Chaque boutique envoie ses commandes par webhook signé. M2 vérifie la signature, contrôle le stock auprès de M1, puis publie la commande sur RabbitMQ pour la confirmation téléphonique."
        actions={
          <button onClick={openForm} data-magnetic className="df-btn is--primary">
            <Plus className="df-btn__icon" strokeWidth={1.75} />
            <RollLabel>Connecter une boutique</RollLabel>
          </button>
        }
      />

      <section data-reveal className="df-stage" aria-labelledby="flow-title">
        <div className="df-stage__head">
          <h2 id="flow-title" className="df-stage__title">
            <span className="df-stage__live" />
            Flux des commandes en direct
          </h2>
          {testable && (
            <Link href={`/integrations/shops/${testable.id}?tab=test`} className="df-btn is--stage is--small">
              <Send className="df-btn__icon" strokeWidth={1.75} />
              <RollLabel>Envoyer une commande test</RollLabel>
            </Link>
          )}
        </div>
        <div className="df-stage__body">
          <FlowMap orders={allOrders} counts={totals} />
        </div>
        <dl className="df-stage__stats">
          <div className="df-stage__stat">
            <dt>Commandes reçues</dt>
            <dd>
              <CountUp value={grandTotal} />
            </dd>
          </div>
          <div className="df-stage__stat">
            <dt>Montant importé</dt>
            <dd>
              {revenue.amount.toLocaleString("fr-FR", { maximumFractionDigits: 0 })}
              <small>{revenue.currency}</small>
            </dd>
          </div>
          <div className="df-stage__stat">
            <dt>Taux d&apos;import</dt>
            <dd>
              {successRate}
              <small>%</small>
            </dd>
            <span className="df-meter" aria-hidden>
              <span style={{ width: `${successRate}%` }} />
            </span>
          </div>
          <div className="df-stage__stat">
            <dt>Boutiques actives</dt>
            <dd>
              <CountUp value={activeShops} />
              <small>sur {shops?.length ?? 0}</small>
            </dd>
          </div>
        </dl>
      </section>

      {error && <ErrorBanner message={error} onRetry={load} />}

      <section className="flex flex-col gap-[1.5em] pt-[2em]">
        <div data-reveal className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1em] pb-[1.25em] border-b border-[var(--df-line)]">
          <div className="flex items-baseline gap-[0.75em]">
            <h2 className="df-h-l">Vos boutiques</h2>
            {shops && <span className="df-mono text-[0.875em] text-[var(--df-muted)]">({String(shops.length).padStart(2, "0")})</span>}
          </div>
          <div className="flex flex-col sm:flex-row gap-[0.5em]">
            <div ref={filters} className="df-seg is--light" role="tablist" aria-label="Plateforme">
              <span data-flip-bg className="df-seg__bg" />
              {(["ALL", "SHOPIFY", "WOOCOMMERCE"] as const).map((p) => (
                <button
                  key={p}
                  role="tab"
                  aria-selected={platform === p}
                  data-flip-item
                  data-flip-active={platform === p ? "" : undefined}
                  onClick={() => setPlatform(p)}
                  className="df-seg__item"
                >
                  <span className="df-seg__label">{p === "ALL" ? "Toutes" : p === "SHOPIFY" ? "Shopify" : "WooCommerce"}</span>
                </button>
              ))}
            </div>
            <SearchInput value={query} onChange={setQuery} placeholder="Nom ou domaine…" />
          </div>
        </div>

        {shops === null && !error && (
          <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-[0.75em]">
            {[0, 1, 2].map((i) => (
              <Skeleton key={i} className="h-[16em]" />
            ))}
          </div>
        )}

        {shops && shops.length === 0 && (
          <div className="df-card">
            <EmptyState
              icon={Store}
              title="Aucune boutique connectée"
              hint="Connectez une boutique Shopify ou WooCommerce : M2 vous donnera l'URL du webhook et le secret de signature."
              action={
                <button onClick={openForm} className="df-btn is--primary">
                  <Plus className="df-btn__icon" />
                  <RollLabel>Connecter une boutique</RollLabel>
                </button>
              }
            />
          </div>
        )}

        {shops && shops.length > 0 && visible.length === 0 && (
          <div className="df-card">
            <EmptyState icon={Store} title="Aucune boutique ne correspond" hint="Modifiez la recherche ou le filtre de plateforme." />
          </div>
        )}

        {visible.length > 0 && (
          <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-[0.75em]">
            {visible.map((shop) => {
              const c = counts[shop.id] ?? EMPTY;
              const total = STATUSES.reduce((s, k) => s + c[k], 0);
              return (
                <Link key={shop.id} data-reveal href={`/integrations/shops/${shop.id}`} className={`df-card is--link p-[1.5em] flex flex-col gap-[1.5em] ${shop.active ? "" : "is--off"}`}>
                  <div className="flex items-start justify-between gap-[1em]">
                    <ShopAvatar name={shop.name} platform={shop.platform} />
                    <ArrowChip />
                  </div>

                  <div className="flex flex-col gap-[0.5em] min-w-0">
                    <h3 className="df-h-m truncate">{shop.name}</h3>
                    <p className="df-small flex items-center gap-[0.375em] truncate">
                      <Globe className="w-[0.875em] h-[0.875em] shrink-0" strokeWidth={1.5} />
                      <span className="df-mono truncate">{shop.domain}</span>
                    </p>
                    <div className="flex items-center gap-[0.375em] pt-[0.25em]">
                      <PlatformBadge platform={shop.platform} />
                      <span className={`df-pill ${shop.active ? "is--imported" : "is--neutral"}`}>
                        <span className="df-pill__dot" />
                        {shop.active ? "Active" : "Désactivée"}
                      </span>
                    </div>
                  </div>

                  <div className="flex flex-col gap-[0.75em] mt-auto">
                    <div className="flex items-baseline justify-between">
                      <span className="df-small">Commandes</span>
                      <span className="font-bold tabular-nums">{total}</span>
                    </div>
                    <StatusBar counts={c} />
                    <div className="grid grid-cols-4 gap-[0.5em]">
                      {STATUSES.map((status) => (
                        <div key={status} className="flex items-center gap-[0.375em] text-[0.8125em]" title={STATUS_META[status].label}>
                          <span className="w-[0.5em] h-[0.5em] rounded-full" style={{ background: STATUS_META[status].color }} />
                          <span className="df-mono">{c[status]}</span>
                        </div>
                      ))}
                    </div>
                  </div>

                  <hr className="df-hr" />
                  <span className="df-small">{lastOrder[shop.id] ? `Dernière commande ${timeAgo(lastOrder[shop.id])}` : "Aucune commande reçue"}</span>
                </Link>
              );
            })}
          </div>
        )}
      </section>

      {showForm && (
        <ConnectDialog
          created={created}
          onClose={() => {
            setShowForm(false);
            setCreated(null);
          }}
          onCreated={(result) => {
            rememberSecret(result.shop.id, result.webhookSecret);
            setCreated(result);
            load();
          }}
        />
      )}
    </div>
  );
}

function ConnectDialog({
  created,
  onClose,
  onCreated,
}: {
  created: ShopConnected | null;
  onClose: () => void;
  onCreated: (result: ShopConnected) => void;
}) {
  const [name, setName] = useState("");
  const [platform, setPlatform] = useState<Platform>("SHOPIFY");
  const [domain, setDomain] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const card = useIntro<HTMLDivElement>({ y: "2em", autoAlpha: 0 });
  useEscape(onClose);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onCreated(await m2<ShopConnected>("integrations/shops", { method: "POST", body: JSON.stringify({ name, platform, domain }) }));
    } catch (err) {
      setError(err instanceof M2Error ? err.message : "Erreur inattendue");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div className="df-overlay" onClick={onClose} />
      <div className="df-dialog df-scroll" role="dialog" aria-modal="true" aria-labelledby="connect-title">
        <div ref={card}>
          <div className="flex items-start justify-between gap-[1em] p-[1.75em_1.75em_1.25em]">
            <div className="flex flex-col gap-[0.75em]">
              <span className={`df-eyebrow ${created ? "is--aqua" : "is--sky"}`}>{created ? "Étape 2 sur 2" : "Étape 1 sur 2"}</span>
              <h2 id="connect-title" className="df-h-m">
                {created ? "Boutique connectée" : "Connecter une boutique"}
              </h2>
            </div>
            <button onClick={onClose} className="df-iconbtn" aria-label="Fermer (Échap)">
              <X className="w-[1em] h-[1em]" />
            </button>
          </div>
          <hr className="df-hr" />

          {created ? (
            <div className="p-[1.75em] flex flex-col gap-[1.25em]">
              <p className="df-p flex items-center gap-[0.5em]">
                <CheckCircle2 className="w-[1.125em] h-[1.125em] text-[var(--df-aqua)] shrink-0" />
                <span>
                  <strong className="font-medium text-[var(--df-text)]">{created.shop.name}</strong> est prête : renseignez ces valeurs dans la boutique.
                </span>
              </p>
              <Field label="URL du webhook" value={created.shop.webhookUrl} />
              <Field label={`En-tête de signature (${created.shop.platform === "SHOPIFY" ? "Shopify" : "WooCommerce"})`} value={created.shop.signatureHeader} />
              <Field label="Secret de signature" value={created.webhookSecret} secret />
              <div className="flex gap-[0.75em] p-[1em] rounded-[0.5em] text-[0.8125em] leading-[1.5]" style={{ background: "var(--df-amber-soft)", color: "#7a5200" }}>
                <AlertTriangle className="w-[1.25em] h-[1.25em] shrink-0" />
                <span>
                  Le secret n&apos;est affiché qu&apos;une seule fois : M2 ne le renvoie plus. Copiez-le maintenant. Il reste mémorisé pour cet onglet seulement,
                  afin de tester les webhooks.
                </span>
              </div>
              <div className="flex justify-end gap-[0.5em] pt-[0.5em]">
                <button onClick={onClose} className="df-btn is--ghost">
                  <RollLabel>Fermer</RollLabel>
                </button>
                <Link href={`/integrations/shops/${created.shop.id}`} className="df-btn is--primary">
                  <RollLabel>Ouvrir la boutique</RollLabel>
                  <ArrowRight className="df-btn__icon" />
                </Link>
              </div>
            </div>
          ) : (
            <form onSubmit={submit} className="p-[1.75em] flex flex-col gap-[1.5em]">
              <div>
                <span className="df-label">Plateforme</span>
                <div className="grid grid-cols-2 gap-[0.5em]">
                  {(["SHOPIFY", "WOOCOMMERCE"] as Platform[]).map((p) => (
                    <button type="button" key={p} onClick={() => setPlatform(p)} aria-pressed={platform === p} className="df-choice flex flex-col items-start gap-[0.75em]">
                      <PlatformBadge platform={p} />
                      <span className="df-small df-mono">{p === "SHOPIFY" ? "X-Shopify-Hmac-Sha256" : "X-WC-Webhook-Signature"}</span>
                    </button>
                  ))}
                </div>
              </div>
              <div>
                <label className="df-label" htmlFor="shop-name">
                  Nom de la boutique
                </label>
                <input id="shop-name" required autoFocus maxLength={120} value={name} onChange={(e) => setName(e.target.value)} placeholder="DropFlow Tunis" className="df-input" />
              </div>
              <div>
                <label className="df-label" htmlFor="shop-domain">
                  Domaine
                </label>
                <input
                  id="shop-domain"
                  required
                  value={domain}
                  onChange={(e) => setDomain(e.target.value)}
                  placeholder={platform === "SHOPIFY" ? "dropflow-tunis.myshopify.com" : "boutique.tn"}
                  className="df-input df-mono"
                />
              </div>
              {error && <ErrorBanner message={error} />}
              <div className="flex justify-end gap-[0.5em] pt-[0.5em]">
                <button type="button" onClick={onClose} className="df-btn is--ghost">
                  <RollLabel>Annuler</RollLabel>
                </button>
                <button disabled={busy || !name.trim() || !domain.trim()} className="df-btn is--primary">
                  {busy ? <span className="w-[1em] h-[1em] rounded-full border-2 border-black/20 border-t-black animate-spin" /> : <Store className="df-btn__icon" />}
                  <RollLabel>{busy ? "Connexion…" : "Connecter"}</RollLabel>
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </>
  );
}

function Field({ label, value, secret = false }: { label: string; value: string; secret?: boolean }) {
  return (
    <div>
      <div className="df-label flex items-center gap-[0.375em]">
        {secret && <KeyRound className="w-[1.1em] h-[1.1em]" />}
        {label}
      </div>
      <div className="flex items-center gap-[0.5em]">
        <code className="df-code" title={value} style={secret ? { background: "var(--df-aqua-soft)", borderColor: "var(--df-aqua-line)" } : undefined}>
          {value}
        </code>
        <CopyButton value={value} />
      </div>
    </div>
  );
}
