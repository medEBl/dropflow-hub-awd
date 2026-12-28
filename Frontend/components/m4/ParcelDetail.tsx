"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { FileText, Printer } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { dateTime, ErrorBanner, Skeleton, Toast, type ToastMsg } from "@/components/m2/ui";
import { ORDER_ROLES } from "@/lib/m3";
import { EXCHANGE_ROLES } from "@/lib/m6";
import { ACTION_LABEL, can, INCIDENTS, logistics, M4Error, nextAction, PIPELINE, STATUS_META, type Parcel, type Pickup } from "@/lib/m4";
import ActionDialog from "./ActionDialog";
import { Dialog, ItemLine, LoadError, ParcelStatusBadge, tnd } from "./ui";

const PICKUP_STATUS = (parcel: Parcel): Pickup["status"] =>
  parcel.status === "TO_COLLECT" ? "TO_COLLECT" : parcel.status === "ANOMALY" ? "FAILED" : "COLLECTED";

/** Un colis : son avancement, son contenu, son expédition, la prochaine action et le bordereau. */
export default function ParcelDetail({ id, roles }: { id: string; roles: string[] }) {
  const [parcel, setParcel] = useState<Parcel | null>(null);
  const [pickup, setPickup] = useState<Pickup | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [acting, setActing] = useState(false);
  const [showLabel, setShowLabel] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);
  const closeToast = useCallback(() => setToast(null), []);
  const canAct = can.act(roles);

  const load = useCallback(async () => {
    try {
      const p = await logistics.parcel(id);
      setParcel(p);
      setError(null);
      // La mission de collecte (fournisseur, agent) n'est lisible que par LOGISTICS et ADMIN
      if (canAct) setPickup((await logistics.pickups(PICKUP_STATUS(p))).find((x) => x.parcelId === p.id) ?? null);
    } catch (e) {
      setError(e instanceof M4Error && e.status === 404 ? `Le colis #${id} n'existe pas ou ne vous appartient pas.` : e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [id, canAct]);

  useEffect(() => {
    load();
  }, [load]);

  const root = useEnter<HTMLDivElement>();
  const action = parcel ? nextAction(parcel.status) : null;
  const allowed = (wanted: string[]) => roles.some((r) => wanted.includes(r));

  return (
    <div ref={root} className="flex flex-col gap-[2em] pt-[2em]">
      <nav aria-label="Fil d'Ariane" className="df-small">
        <Link href="/logistics" className="df-textlink !text-[1em]">
          Logistique
        </Link>
        <span aria-hidden> › </span>
        <span className="df-mono">#{id}</span>
      </nav>

      {error && <LoadError message={error} onRetry={load} />}
      {!parcel && !error && <Skeleton className="h-[24em]" />}

      {parcel && (
        <>
          <header data-reveal className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1.5em]">
            <div className="flex flex-col gap-[1em] min-w-0">
              <h1 className="df-h-l">Colis #{parcel.id}</h1>
              <div className="flex flex-wrap items-center gap-[0.5em_1.25em] df-small">
                <ParcelStatusBadge status={parcel.status} />
                {parcel.trackingNumber && <span className="df-mono text-[var(--df-text)]">{parcel.trackingNumber}</span>}
                <span>Créé le {dateTime(parcel.createdAt)}</span>
              </div>
            </div>
            {canAct && (
              <div className="flex flex-wrap gap-[0.5em] shrink-0">
                {parcel.trackingNumber && (
                  <button type="button" onClick={() => setShowLabel(true)} className="df-btn is--ghost">
                    <FileText className="df-btn__icon" />
                    <RollLabel>Bordereau</RollLabel>
                  </button>
                )}
                {action && (
                  <button type="button" onClick={() => setActing(true)} className="df-btn is--primary">
                    <RollLabel>{ACTION_LABEL[action]}</RollLabel>
                  </button>
                )}
              </div>
            )}
          </header>

          {parcel.failureReason && <ErrorBanner message={`${STATUS_META[parcel.status].label} : ${parcel.failureReason}`} />}

          <Steps parcel={parcel} pickup={pickup} />

          <div data-reveal className="grid grid-cols-1 lg:grid-cols-2 gap-[1em]">
            <section className="df-card p-[2em] flex flex-col gap-[1.25em]">
              <h2 className="df-h-s">Contenu</h2>
              <dl className="m4-kv">
                <dt>Commande</dt>
                <dd>{parcel.orderId == null ? "—" : allowed(ORDER_ROLES) ? <Link className="m4-idlink" href={`/orders/${parcel.orderId}`}>#{parcel.orderId}</Link> : `#${parcel.orderId}`}</dd>
                {parcel.exchangeId != null && (
                  <>
                    <dt>Échange</dt>
                    <dd>{allowed(EXCHANGE_ROLES) ? <Link className="m4-idlink" href={`/exchanges/${parcel.exchangeId}`}>#{parcel.exchangeId}</Link> : `#${parcel.exchangeId}`}</dd>
                  </>
                )}
                <dt>Marchand</dt>
                <dd className="df-mono">{parcel.merchantId ?? "—"}</dd>
                <dt>Produits</dt>
                <dd>
                  <ul className="m4-items">
                    {parcel.items.map((item, i) => (
                      <li key={i}>
                        <ItemLine item={item} />
                        {item.sku && item.productId && <div className="df-small df-mono">{item.productId}</div>}
                      </li>
                    ))}
                  </ul>
                </dd>
                {pickup && (
                  <>
                    <dt>Fournisseur</dt>
                    <dd className="df-mono">{pickup.supplierId ?? "—"}</dd>
                    <dt>Collecté par</dt>
                    <dd>{pickup.collectedBy ?? "—"}</dd>
                  </>
                )}
              </dl>
            </section>
            <section className="df-card p-[2em] flex flex-col gap-[1.25em]">
              <h2 className="df-h-s">Expédition</h2>
              <dl className="m4-kv">
                <dt>Transporteur</dt>
                <dd>{parcel.carrierName ?? "—"}</dd>
                <dt>N° de suivi</dt>
                <dd className="df-mono">{parcel.trackingNumber ?? "—"}</dd>
                <dt>Poids</dt>
                <dd>{parcel.packageWeightGrams != null ? `${parcel.packageWeightGrams.toLocaleString("fr-FR")} g` : "—"}</dd>
                <dt>À encaisser</dt>
                <dd>{parcel.type === "ORDER" ? tnd(parcel.codAmount) : "Rien (colis de remplacement)"}</dd>
                {parcel.type === "ORDER" && (
                  <>
                    <dt>Encaissé</dt>
                    <dd>{tnd(parcel.codCollected)}</dd>
                  </>
                )}
              </dl>
            </section>
          </div>
        </>
      )}

      {parcel && acting && action && (
        <ActionDialog
          parcel={parcel}
          action={action}
          carriers={[]}
          onClose={() => setActing(false)}
          onDone={(text) => {
            setActing(false);
            setToast({ kind: "success", text });
            load();
          }}
          onStale={(text) => {
            setActing(false);
            setToast({ kind: "error", text });
            load();
          }}
        />
      )}
      {parcel && showLabel && <LabelDialog id={parcel.id} onClose={() => setShowLabel(false)} />}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}

function Steps({ parcel, pickup }: { parcel: Parcel; pickup: Pickup | null }) {
  const incident = INCIDENTS.includes(parcel.status);
  // Produit indisponible : arrêt à la collecte ; livraison échouée : arrêt à la livraison
  const stage = parcel.status === "ANOMALY" ? 1 : parcel.status === "FAILED" ? 4 : PIPELINE.indexOf(parcel.status);
  const dates = [parcel.createdAt, pickup?.collectedAt, parcel.packedAt, parcel.shippedAt, parcel.deliveredAt];
  return (
    <ol data-reveal className="m4-steps" style={{ ["--c" as string]: STATUS_META[parcel.status].color }} aria-label="Avancement du colis">
      {PIPELINE.map((s, i) => (
        <li key={s} className={`m4-step ${i < stage ? "is--done" : i === stage ? "is--current" : ""}`} aria-current={i === stage ? "step" : undefined}>
          <span className="m4-step__name">{incident && i === stage ? STATUS_META[parcel.status].label : STATUS_META[s].label}</span>
          <span className="df-small">{dates[i] ? dateTime(dates[i]) : ""}</span>
        </li>
      ))}
    </ol>
  );
}

function LabelDialog({ id, onClose }: { id: number; onClose: () => void }) {
  const [text, setText] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(() => {
    logistics.label(id).then(
      (t) => {
        setText(t);
        setError(null);
      },
      (e: Error) => setError(e.message)
    );
  }, [id]);
  useEffect(load, [load]);

  return (
    <Dialog title={`Bordereau du colis #${id}`} onClose={onClose}>
      {error && <LoadError message={error} onRetry={load} />}
      {!text && !error && <Skeleton className="h-[12em]" />}
      {text && <pre className="m4-label">{text.trim()}</pre>}
      <div className="flex justify-end">
        <button type="button" disabled={!text} onClick={() => window.print()} className="df-btn is--primary">
          <Printer className="df-btn__icon" />
          <RollLabel>Imprimer</RollLabel>
        </button>
      </div>
    </Dialog>
  );
}
