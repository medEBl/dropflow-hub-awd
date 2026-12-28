"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { PackageCheck, PhoneCall } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { dateTime, EmptyState, Skeleton, Toast, type ToastMsg } from "@/components/m2/ui";
import {
  CALLABLE,
  can,
  M3Error,
  MAX_NO_ANSWER,
  orders,
  OUTCOME_LABEL,
  STATUS_META,
  type HistoryLine,
  type Order,
} from "@/lib/m3";
import { ConfirmDialog, LoadError, OrderStatusBadge, tnd } from "./ui";

type Tab = "details" | "calls" | "history";
const TABS: { id: Tab; label: string }[] = [
  { id: "details", label: "Détails" },
  { id: "calls", label: "Appels" },
  { id: "history", label: "Historique" },
];

/** Une commande (modèle « Detail / Record ») : statut, cycle de vie, détails, appels, historique, et la clôture pour la logistique. */
export default function OrderDetail({ id, roles }: { id: string; roles: string[] }) {
  const [order, setOrder] = useState<Order | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>("details");
  const [closing, setClosing] = useState(false);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);

  const load = useCallback(async () => {
    try {
      setOrder(await orders.get(id));
      setError(null);
    } catch (e) {
      setError(e instanceof M3Error && e.status === 404 ? `La commande #${id} n'existe pas.` : e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  const close = async () => {
    if (!order) return;
    setBusy(true);
    try {
      await orders.close(order.id);
      setToast({ kind: "success", text: `Commande #${order.id} clôturée : M6 peut maintenant ouvrir un échange` });
      setClosing(false);
      await load();
    } catch (e) {
      if (e instanceof M3Error && e.status === 401) {
        setClosing(false);
        setError(e.message); // session expirée : le bandeau propose de se reconnecter
        return;
      }
      setToast({ kind: "error", text: e instanceof Error ? e.message : "Erreur inattendue" });
    } finally {
      setBusy(false);
    }
  };

  const root = useEnter<HTMLDivElement>();
  const showClose = order?.status === "CONFIRMED" && can.close(roles);
  const showCall = order !== null && CALLABLE.includes(order.status) && can.call(roles);

  return (
    <div ref={root} className="flex flex-col gap-[2em] pt-[2em]">
      <nav aria-label="Fil d'Ariane" className="df-small">
        <Link href="/orders" className="df-textlink !text-[1em]">
          Commandes
        </Link>
        <span aria-hidden> › </span>
        <span className="df-mono">#{id}</span>
      </nav>

      {error && <LoadError message={error} onRetry={load} />}
      {!order && !error && <Skeleton className="h-[24em]" />}

      {order && (
        <>
          <header data-reveal className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1.5em]">
            <div className="flex flex-col gap-[1em] min-w-0">
              <span className="df-eyebrow is--aqua">{order.source === "MANUAL" ? "Saisie manuelle" : `Importée · ${order.source}`}</span>
              <h1 className="df-h-l">Commande #{order.id}</h1>
              <div className="flex flex-wrap items-center gap-[0.5em_1.25em] df-small">
                <OrderStatusBadge status={order.status} />
                <span>
                  Client <strong className="text-[var(--df-text)]">{order.customer?.fullName ?? "—"}</strong>
                </span>
                <span>
                  Total <span className="df-mono text-[var(--df-text)]">{tnd(order.totalAmount)}</span>
                </span>
                <span>
                  Marchand <span className="df-mono text-[var(--df-text)]">{order.merchantId}</span>
                </span>
                <span>Reçue le {dateTime(order.createdAt)}</span>
              </div>
            </div>
            <div className="flex flex-wrap gap-[0.5em] shrink-0">
              {showCall && (
                <Link href={`/call-center?order=${order.id}`} className="df-btn is--ghost">
                  <PhoneCall className="df-btn__icon" />
                  <RollLabel>Traiter dans le call center</RollLabel>
                </Link>
              )}
              {showClose && (
                <button type="button" onClick={() => setClosing(true)} className="df-btn is--primary">
                  <PackageCheck className="df-btn__icon" />
                  <RollLabel>Clôturer la commande</RollLabel>
                </button>
              )}
            </div>
          </header>

          <Lifecycle order={order} />

          <section data-reveal className="df-card overflow-hidden">
            <Tabs tab={tab} onTab={setTab} calls={order.attempts.length} />
            <div role="tabpanel" id={`m3-panel-${tab}`} aria-labelledby={`m3-tab-${tab}`} className="p-[2em]">
              {tab === "details" && <Details order={order} />}
              {tab === "calls" && <Calls order={order} />}
              {tab === "history" && <History id={order.id} status={order.status} />}
            </div>
          </section>

          {!showClose && order.status === "CONFIRMED" && (
            <p className="df-small">La clôture (commande livrée) est faite par la logistique (rôle LOGISTICS) ou un administrateur.</p>
          )}
        </>
      )}

      {closing && order && (
        <ConfirmDialog
          title={`Clôturer la commande #${order.id} ?`}
          body={
            <>
              La commande passe de <strong>Confirmée</strong> à <strong>Clôturée</strong> : elle est considérée comme livrée. M6 pourra alors ouvrir
              une demande d&apos;échange. Cette action est définitive.
            </>
          }
          confirmLabel={`Clôturer la commande #${order.id}`}
          cancelLabel="Garder confirmée"
          busy={busy}
          onConfirm={close}
          onClose={() => setClosing(false)}
        />
      )}

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** À appeler → Confirmée (ou Annulée) → Clôturée, coloré selon l'avancement. */
function Lifecycle({ order }: { order: Order }) {
  const s = order.status;
  const stage = s === "CLOSED" ? 2 : s === "CONFIRMED" || s === "CANCELLED" ? 1 : 0;
  const steps = [
    CALLABLE.includes(s) ? STATUS_META[s].label : "Appel du client",
    s === "CANCELLED" ? "Annulée" : "Confirmée (stock déduit)",
    s === "CANCELLED" ? "Pas de livraison" : "Clôturée (livrée)",
  ];
  return (
    <div data-reveal className="m3-steps" style={{ ["--c" as string]: STATUS_META[s].color }}>
      {steps.map((label, i) => {
        const state = i < stage ? "is--done" : i === stage && !(s === "CANCELLED" && i === 2) ? "is--current" : "";
        return (
          <div key={i} className={`m3-step ${state}`}>
            <span className="m3-step__bar" />
            <span className="m3-step__label">
              {i + 1}. {label}
            </span>
          </div>
        );
      })}
    </div>
  );
}

/** Onglets accessibles au clavier (flèches gauche / droite). */
function Tabs({ tab, onTab, calls }: { tab: Tab; onTab: (t: Tab) => void; calls: number }) {
  const refs = useRef<(HTMLButtonElement | null)[]>([]);
  const move = (from: number, step: number) => {
    const next = (from + step + TABS.length) % TABS.length;
    onTab(TABS[next].id);
    refs.current[next]?.focus();
  };
  return (
    <div className="m3-tabs px-[1em]" role="tablist" aria-label="Sections de la commande">
      {TABS.map((t, i) => (
        <button
          key={t.id}
          ref={(el) => {
            refs.current[i] = el;
          }}
          id={`m3-tab-${t.id}`}
          role="tab"
          type="button"
          aria-selected={tab === t.id}
          aria-controls={`m3-panel-${t.id}`}
          tabIndex={tab === t.id ? 0 : -1}
          className="m3-tab"
          onClick={() => onTab(t.id)}
          onKeyDown={(e) => {
            if (e.key === "ArrowRight") move(i, 1);
            if (e.key === "ArrowLeft") move(i, -1);
          }}
        >
          {t.label}
          {t.id === "calls" && <span className="df-seg__count ml-[0.5em]">{calls}</span>}
        </button>
      ))}
    </div>
  );
}

function Details({ order }: { order: Order }) {
  const c = order.customer;
  return (
    <div className="flex flex-col gap-[2em]">
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-[2em]">
        <div className="flex flex-col gap-[1em]">
          <h2 className="df-h-s">Client</h2>
          <dl className="m3-kv">
            <dt>Nom</dt>
            <dd>{c?.fullName ?? "—"}</dd>
            <dt>Téléphone</dt>
            <dd className="df-mono">{c?.phone ?? "—"}</dd>
            <dt>Adresse</dt>
            <dd>{c?.address || "— (à vérifier pendant l'appel)"}</dd>
            <dt>Ville</dt>
            <dd>{c?.city || "—"}</dd>
          </dl>
        </div>
        <div className="flex flex-col gap-[1em]">
          <h2 className="df-h-s">Commande</h2>
          <dl className="m3-kv">
            <dt>Source</dt>
            <dd>{order.source}</dd>
            <dt>Réf. externe</dt>
            <dd className="df-mono">{order.externalId}</dd>
            <dt>Marchand</dt>
            <dd className="df-mono">{order.merchantId}</dd>
            <dt>Agent</dt>
            <dd>{order.assignedAgentId ?? "—"}</dd>
            <dt>Notes</dt>
            <dd>{order.notes || "—"}</dd>
          </dl>
        </div>
      </div>

      <div className="flex flex-col gap-[1em]">
        <h2 className="df-h-s">Articles</h2>
        <div className="overflow-x-auto border border-[var(--df-line)] rounded-[0.75em]">
          <table className="df-table">
            <thead>
              <tr>
                <th scope="col">Produit (M1)</th>
                <th scope="col">SKU</th>
                <th scope="col">Qté</th>
                <th scope="col">Prix fournisseur</th>
                <th scope="col">Prix de vente</th>
                <th scope="col">Sous-total</th>
              </tr>
            </thead>
            <tbody>
              {order.items.map((i) => (
                <tr key={i.id}>
                  <td className="df-mono">{i.productId}</td>
                  <td className="df-mono">{i.variantSku ?? <span style={{ color: "var(--df-coral)" }}>manquant</span>}</td>
                  <td className="df-mono">{i.quantity}</td>
                  <td className="df-mono">{tnd(i.supplierPrice)}</td>
                  <td className="df-mono">{tnd(i.sellingPrice)}</td>
                  <td className="df-mono">{tnd(i.sellingPrice * i.quantity)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className="df-small">
          Total de la commande (montant à encaisser à la livraison) : <span className="df-mono text-[var(--df-text)]">{tnd(order.totalAmount)}</span>
        </p>
      </div>
    </div>
  );
}

function Calls({ order }: { order: Order }) {
  const noAnswer = order.attempts.filter((a) => a.outcome === "NO_ANSWER").length;
  if (order.attempts.length === 0) {
    return <EmptyState icon={PhoneCall} title="Aucun appel pour l'instant" hint="Les appels du call center apparaîtront ici, avec leur résultat." />;
  }
  return (
    <div className="flex flex-col gap-[1.25em]">
      <p className="df-small">
        Appels sans réponse : <span className="df-mono text-[var(--df-text)]">{noAnswer} / {MAX_NO_ANSWER}</span>
        {noAnswer >= MAX_NO_ANSWER ? " — la commande peut être annulée." : " — après 3, la commande peut être annulée."}
      </p>
      <ol className="m3-timeline">
        {order.attempts.map((a) => (
          <li key={a.id} style={{ ["--c" as string]: a.outcome === "ANSWERED" ? "var(--df-aqua)" : a.outcome === "NO_ANSWER" ? "var(--df-amber)" : "var(--df-coral)" }}>
            <span className="m3-dot" aria-hidden />
            <div className="flex flex-wrap items-baseline justify-between gap-[0.5em]">
              <span className="font-semibold">{OUTCOME_LABEL[a.outcome]}</span>
              <span className="df-small">
                {a.agentId} · {dateTime(a.attemptedAt)}
              </span>
            </div>
          </li>
        ))}
      </ol>
    </div>
  );
}

/** Historique des statuts : chargé seulement quand l'onglet est ouvert (et rechargé si le statut change). */
function History({ id, status }: { id: number; status: string }) {
  const [lines, setLines] = useState<HistoryLine[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(async () => {
    try {
      setLines(await orders.history(id));
      setError(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [id]);
  useEffect(() => {
    load();
  }, [load, status]);

  if (error) return <LoadError message={error} onRetry={load} />;
  if (!lines) return <Skeleton className="h-[8em]" />;
  return (
    <ol className="m3-timeline">
      {lines.map((h, i) => (
        <li key={i} style={{ ["--c" as string]: STATUS_META[h.toStatus].color }}>
          <span className="m3-dot" aria-hidden />
          <div className="flex flex-wrap items-baseline justify-between gap-[0.5em]">
            <span>
              {h.fromStatus ? (
                <>
                  {STATUS_META[h.fromStatus].label} → <strong>{STATUS_META[h.toStatus].label}</strong>
                </>
              ) : (
                <>
                  Création : <strong>{STATUS_META[h.toStatus].label}</strong>
                </>
              )}
            </span>
            <span className="df-small">
              {h.changedBy} · {dateTime(h.changedAt)}
            </span>
          </div>
        </li>
      ))}
    </ol>
  );
}
