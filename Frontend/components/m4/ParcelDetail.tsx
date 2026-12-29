"use client";

import { useState } from "react";
import Link from "next/link";
import { AlertTriangle, ArrowRight, Boxes, PackageCheck, PackageOpen, Printer, Truck, Warehouse } from "lucide-react";
import { number } from "@/lib/format";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { useLoad } from "@/components/ui/hooks";
import { dateTime, Dialog, ErrorBanner, Note, PageHeader, Skeleton, Steps, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName, UserName } from "@/components/ui/people";
import { ApiError } from "@/lib/http";
import { ORDER_ROLES } from "@/lib/m3";
import { ACTION_LABEL, can, INCIDENTS, logistics, nextAction, PIPELINE, STATUS_META, type Parcel, type Pickup } from "@/lib/m4";
import { EXCHANGE_ROLES } from "@/lib/m6";
import { hasRole, type CurrentUser } from "@/lib/roles";
import ActionDialog from "./ActionDialog";
import { origin, ParcelStatusBadge } from "./ui";

const ICONS = [Warehouse, PackageOpen, Boxes, Truck, PackageCheck];
const pickupStatus = (p: Parcel): Pickup["status"] => (p.status === "TO_COLLECT" ? "TO_COLLECT" : p.status === "ANOMALY" ? "FAILED" : "COLLECTED");

/** Un colis : son avancement, son contenu, son transport et la prochaine étape. */
export default function ParcelDetail({ id, user }: { id: string; user: CurrentUser }) {
  const canAct = can.act(user.roles);
  const { data, error, reload } = useLoad(
    async () => {
      const parcel = await logistics.parcel(id).catch((e) => {
        throw e instanceof ApiError && e.status === 404 ? new Error(`Le colis #${id} n'existe pas.`) : e;
      });
      // La collecte (fournisseur, qui, quand) n'est lisible que par la logistique
      const pickup = canAct ? ((await logistics.pickups(pickupStatus(parcel)).catch(() => [])).find((p) => p.parcelId === parcel.id) ?? null) : null;
      return { parcel, pickup };
    },
    { key: id, every: 10000 }
  );
  const [acting, setActing] = useState(false);
  const [printing, setPrinting] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);
  const known = useProducts(data?.parcel.items.map((i) => i.productId) ?? []);
  const root = useEnter<HTMLDivElement>();

  if (error && !data) return <ErrorBanner message={error} onRetry={reload} />;
  if (!data) return <Skeleton className="h-[28rem]" />;

  const { parcel, pickup } = data;
  const action = nextAction(parcel.status);
  const finish = (kind: "success" | "error") => (text: string) => {
    setActing(false);
    setToast({ kind, text });
    reload();
  };
  const source =
    parcel.type === "ORDER"
      ? hasRole(user.roles, ...ORDER_ROLES) && parcel.orderId && `/orders/${parcel.orderId}`
      : hasRole(user.roles, ...EXCHANGE_ROLES) && parcel.exchangeId && `/exchanges/${parcel.exchangeId}`;

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        title={`Colis #${parcel.id}`}
        actions={
          canAct && (
            <>
              {parcel.trackingNumber && (
                <button type="button" onClick={() => setPrinting(true)} className="df-btn">
                  <Printer className="df-btn__icon" /> Bordereau
                </button>
              )}
              {action && (
                <button type="button" onClick={() => setActing(true)} className="df-btn is--primary">
                  {ACTION_LABEL[action]} <ArrowRight className="df-btn__icon" />
                </button>
              )}
            </>
          )
        }
      >
        <div className="flex flex-wrap items-center gap-3 pt-1">
          <ParcelStatusBadge status={parcel.status} />
          <span className="df-small">Créé le {dateTime(parcel.createdAt)}</span>
        </div>
      </PageHeader>
      {parcel.failureReason && (
        <Note tone="warn">
          <b>{STATUS_META[parcel.status].label}.</b> {parcel.failureReason}
        </Note>
      )}
      <section data-reveal className="df-card p-6">
        <Progress parcel={parcel} pickup={pickup} />
      </section>
      <div className="grid lg:grid-cols-2 gap-6 items-start">
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Contenu</h2>
          <ul className="flex flex-col gap-4">
            {parcel.items.map((item, i) => (
              <li key={i} className="flex items-center justify-between gap-4">
                <ItemName product={known.get(item.productId ?? "")} sku={item.sku} fallback={item.productId} />
                {item.quantity != null && <b className="whitespace-nowrap">× {item.quantity}</b>}
              </li>
            ))}
          </ul>
          <hr className="df-hr" />
          <dl className="df-kv">
            <dt>Origine</dt>
            <dd>
              {source ? (
                <Link href={source} className="df-idlink">
                  {origin(parcel)}
                </Link>
              ) : (
                origin(parcel)
              )}
            </dd>
            {can.allMerchants(user.roles) && (
              <>
                <dt>Vendeur</dt>
                <dd>
                  <PersonName id={parcel.merchantId} />
                </dd>
              </>
            )}
            {pickup && (
              <>
                <dt>Fournisseur</dt>
                <dd>
                  <PersonName id={pickup.supplierId} />
                </dd>
                {pickup.collectedBy && (
                  <>
                    <dt>Collecté par</dt>
                    <dd>
                      <UserName login={pickup.collectedBy} user={user} />
                    </dd>
                  </>
                )}
              </>
            )}
          </dl>
        </section>
        <section data-reveal className="df-card p-6 flex flex-col gap-5">
          <h2 className="df-h-s">Transport et paiement</h2>
          <dl className="df-kv">
            {canAct && <RecipientRows id={parcel.id} />}
            <dt>Transporteur</dt>
            <dd>{parcel.carrierName ?? "Choisi à l'emballage"}</dd>
            <dt>N° de suivi</dt>
            <dd>{parcel.trackingNumber ?? "Créé à l'emballage"}</dd>
            {parcel.packageWeightGrams != null && (
              <>
                <dt>Poids</dt>
                <dd>{number(parcel.packageWeightGrams)} g</dd>
              </>
            )}
            <dt>À encaisser</dt>
            <dd>{parcel.type === "ORDER" ? tnd(parcel.codAmount) : "Rien, colis de remplacement"}</dd>
            {parcel.codCollected != null && (
              <>
                <dt>Encaissé</dt>
                <dd style={{ color: "var(--df-aqua)" }}>{tnd(parcel.codCollected)}</dd>
              </>
            )}
          </dl>
        </section>
      </div>
      {acting && action && <ActionDialog parcel={parcel} action={action} carriers={[]} onClose={() => setActing(false)} onDone={finish("success")} onStale={finish("error")} />}
      {printing && <LabelDialog id={parcel.id} onClose={() => setPrinting(false)} />}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** Nom, téléphone et adresse du client. Si la commande n'est pas lisible, le reste de la fiche s'affiche quand même. */
function RecipientRows({ id }: { id: number }) {
  const { data, error } = useLoad(() => logistics.recipient(id), { key: String(id) });
  const lines = data ? [data.fullName, data.phone, [data.address, data.city].filter(Boolean).join(", ")].filter(Boolean) : [];
  return (
    <>
      <dt>Client à livrer</dt>
      <dd>{data ? lines.map((line) => <div key={line}>{line}</div>) : error ? "Adresse indisponible pour le moment" : "…"}</dd>
    </>
  );
}

function Progress({ parcel, pickup }: { parcel: Parcel; pickup: Pickup | null }) {
  const incident = INCIDENTS.includes(parcel.status);
  // Produit indisponible : arrêt à la collecte. Livraison échouée : arrêt à la livraison.
  const stage = parcel.status === "ANOMALY" ? 1 : parcel.status === "FAILED" ? 4 : PIPELINE.indexOf(parcel.status);
  const dates = [parcel.createdAt, pickup?.collectedAt, parcel.packedAt, parcel.shippedAt, parcel.deliveredAt];
  return (
    <Steps
      current={stage}
      done={parcel.status === "DELIVERED"}
      color={STATUS_META[parcel.status].color}
      steps={PIPELINE.map((s, i) => ({
        key: s,
        label: STATUS_META[incident && i === stage ? parcel.status : s].label,
        icon: incident && i === stage ? AlertTriangle : ICONS[i],
        note: dates[i] ? dateTime(dates[i]) : undefined,
      }))}
    />
  );
}

function LabelDialog({ id, onClose }: { id: number; onClose: () => void }) {
  const { data, error, reload } = useLoad(() => logistics.label(id));
  return (
    <Dialog title={`Bordereau du colis #${id}`} subtitle="À coller sur le colis." onClose={onClose}>
      {error && <ErrorBanner message={error} onRetry={reload} />}
      {!data && !error && <Skeleton className="h-48" />}
      {data && <pre className="df-label-print">{data.trim()}</pre>}
      <div className="flex justify-end">
        <button type="button" disabled={!data} onClick={() => window.print()} className="df-btn is--primary">
          <Printer className="df-btn__icon" /> Imprimer
        </button>
      </div>
    </Dialog>
  );
}
