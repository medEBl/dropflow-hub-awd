"use client";

import { useEffect, useState } from "react";
import { Archive, Boxes, FileEdit, Pencil, Plus, ScanSearch, ShoppingBasket, Store, Undo2, Warehouse } from "lucide-react";
import { useLoad } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, EmptyState, ErrorBanner, Field, messageOf, money, Note, PageHeader, Pager, Pill, plural, Skeleton, TableSkeleton, Toast, type ToastMsg } from "@/components/ui/kit";
import { CountUp, useEnter } from "@/components/ui/motion";
import ProfitCalculator from "@/components/ui/ProfitCalculator";
import { can, MOVEMENT_META, priceRange, products, RESERVATION_META, stockLevel, totalAvailable, type Product, type ProductStatus, type Reservation, type Variant } from "@/lib/m1";
import { ApiError } from "@/lib/http";
import type { CurrentUser } from "@/lib/roles";
import { AddVariantDialog, EditProductDialog, EditVariantDialog, ReserveDialog, StockDialog } from "./Dialogs";
import { Attrs, ProductImage, ProductStatusBadge, StockBadge, StockBar, variantLabel } from "./ui";

type Open = { type: "edit" | "addVariant" } | { type: "editVariant" | "restock" | "set" | "reserve"; variant: Variant } | null;

/** Fiche produit : photo, prix, variantes et stock, puis ce que le compte peut faire (réserver, ou gérer). */
export default function ProductDetail({ id, user }: { id: string; user: CurrentUser }) {
  const manage = can.manage(user.roles);
  const reserve = can.reserve(user.roles);
  const { data: product, error, reload } = useLoad(
    () =>
      products.get(id).catch((e) => {
        throw e instanceof ApiError && e.status === 404 ? new Error("Ce produit n'existe pas ou n'est plus en vente.") : e;
      }),
    { key: id, every: 15000 }
  );
  const [toast, setToast] = useState<ToastMsg>(null);
  const [open, setOpen] = useState<Open>(null);
  const [version, setVersion] = useState(0);
  const [reservationIds, remember] = useSavedReservations(id);
  const root = useEnter<HTMLDivElement>();

  const changed = async (text: string) => {
    setOpen(null);
    setToast({ kind: "success", text });
    setVersion((v) => v + 1);
    await reload();
  };
  const setStatus = async (status: ProductStatus, done: string) => {
    try {
      await products.setStatus(id, status);
      await changed(done);
    } catch (e) {
      setToast({ kind: "error", text: messageOf(e) });
    }
  };
  const close = () => setOpen(null);

  if (error && !product) return <ErrorBanner message={error} onRetry={reload} />;
  if (!product)
    return (
      <div className="grid lg:grid-cols-[24rem_1fr] gap-6">
        <Skeleton className="h-[24rem]" />
        <Skeleton className="h-[24rem]" />
      </div>
    );

  const onSale = product.status === "ACTIVE";
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        title={product.name}
        description={[product.brand, product.category].filter(Boolean).join(" · ") || undefined}
        actions={manage ? <ManageButtons status={product.status} onEdit={() => setOpen({ type: "edit" })} onStatus={setStatus} /> : undefined}
      />

      {product.status === "DRAFT" && <Note tone="warn">Ce produit est un brouillon : vous seul le voyez. Mettez-le en vente pour l&apos;ouvrir aux vendeurs.</Note>}
      {product.status === "ARCHIVED" && <Note tone="warn">Ce produit est archivé : il n&apos;est plus proposé aux vendeurs.</Note>}

      <div className="grid lg:grid-cols-[22rem_minmax(0,1fr)] gap-6 items-start">
        <div data-reveal className="df-card p-3">
          <ProductImage url={product.imageUrl} alt={product.name} size="lg" />
        </div>
        <div className="flex flex-col gap-6 min-w-0">
          <section data-reveal className="df-card p-6 flex flex-col gap-5">
            <div className="flex flex-wrap items-end justify-between gap-4">
              <div>
                <span className="df-small">Prix de gros</span>
                <p className="text-3xl font-extrabold tracking-tight">{priceRange(product)}</p>
              </div>
              <div className="sm:text-right">
                <span className="df-small">Disponible maintenant</span>
                <p className="text-3xl font-extrabold tracking-tight">
                  <CountUp value={totalAvailable(product)} />
                </p>
              </div>
            </div>
            {product.description && <p className="df-p whitespace-pre-line">{product.description}</p>}
            <div className="flex flex-wrap items-center gap-2">
              <ProductStatusBadge status={product.status} />
              <span className="df-attr">{plural(product.variants.length, "variante")}</span>
              {manage && <span className="df-small">Mis à jour le {dateTime(product.updatedAt)}</span>}
            </div>
          </section>
          {!manage && reserve && onSale && <ProfitCalculator cost={Math.min(...product.variants.map((v) => v.wholesalePrice))} currency={product.currency} />}
        </div>
      </div>

      <section data-reveal className="df-card overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-4 p-6 pb-3">
          <h2 className="df-h-s">Variantes et stock</h2>
          {manage && (
            <button type="button" className="df-btn is--small" onClick={() => setOpen({ type: "addVariant" })}>
              <Plus className="df-btn__icon" /> Ajouter une variante
            </button>
          )}
        </div>
        <div className="overflow-x-auto">
          <table className="df-table">
            <thead>
              <tr>
                <th>Variante</th>
                <th>Prix de gros</th>
                <th>Disponible</th>
                {manage && <th>Réservé</th>}
                <th>État</th>
                <th>
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {product.variants.map((v) => (
                <tr key={v.sku}>
                  <td>
                    <b className="block">{Object.keys(v.attributes ?? {}).length ? variantLabel(v) : "Modèle unique"}</b>
                    <span className="df-small">{v.sku}</span>
                  </td>
                  <td data-label="Prix de gros" className="font-bold">{money(v.wholesalePrice, product.currency)}</td>
                  <td data-label="Disponible">
                    <StockBar v={v} />
                  </td>
                  {manage && <td data-label="Réservé">{v.reservedStock ?? "—"}</td>}
                  <td data-label="État">{v.active ? <StockBadge level={stockLevel(v)} /> : <Pill meta={{ label: "Retirée", pill: "is--neutral" }} />}</td>
                  <td>
                    <div className="df-actions !flex-nowrap">
                      {reserve && (
                        <button type="button" className="df-btn is--primary is--small" disabled={!onSale || !v.active || v.availableStock === 0} onClick={() => setOpen({ type: "reserve", variant: v })}>
                          <ShoppingBasket className="df-btn__icon" /> Réserver
                        </button>
                      )}
                      {manage && (
                        <>
                          <button type="button" className="df-btn is--small" onClick={() => setOpen({ type: "restock", variant: v })}>
                            <Warehouse className="df-btn__icon" /> Réapprovisionner
                          </button>
                          <button type="button" className="df-iconbtn" aria-label={`Corriger le stock : ${variantLabel(v)}`} title="Corriger le stock" onClick={() => setOpen({ type: "set", variant: v })}>
                            <ScanSearch />
                          </button>
                          <button type="button" className="df-iconbtn" aria-label={`Modifier : ${variantLabel(v)}`} title="Modifier" onClick={() => setOpen({ type: "editVariant", variant: v })}>
                            <Pencil />
                          </button>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {reserve && <Reservations product={product} ids={reservationIds} version={version} onRemember={remember} onToast={setToast} onCancelled={() => changed("Réservation annulée, les articles sont de nouveau en vente")} />}
      {manage && <Movements product={product} version={version} />}

      {open?.type === "edit" && <EditProductDialog product={product} onClose={close} onDone={() => changed("Produit modifié")} />}
      {open?.type === "addVariant" && <AddVariantDialog product={product} onClose={close} onDone={() => changed("Variante ajoutée")} />}
      {open?.type === "editVariant" && <EditVariantDialog product={product} variant={open.variant} onClose={close} onDone={() => changed("Variante modifiée")} />}
      {(open?.type === "restock" || open?.type === "set") && (
        <StockDialog
          product={product}
          variant={open.variant}
          mode={open.type}
          onClose={close}
          onDone={(r) => changed(r.duplicate ? "Ce bon de livraison était déjà enregistré : le stock n'a pas changé" : `Stock mis à jour : ${r.physicalStock} en stock`)}
        />
      )}
      {open?.type === "reserve" && (
        <ReserveDialog
          product={product}
          variant={open.variant}
          roles={user.roles}
          onClose={close}
          onDone={(r) => {
            remember(r.reservationId);
            changed(`${plural(r.reservedQty, "article réservé", "articles réservés")} jusqu'au ${dateTime(r.expiresAt)}`);
          }}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

function ManageButtons({ status, onEdit, onStatus }: { status: ProductStatus; onEdit: () => void; onStatus: (s: ProductStatus, done: string) => void }) {
  return (
    <>
      <button type="button" className="df-btn" onClick={onEdit}>
        <Pencil className="df-btn__icon" /> Modifier
      </button>
      {status === "ACTIVE" && (
        <button type="button" className="df-btn" onClick={() => onStatus("DRAFT", "Produit retiré de la vente")}>
          <FileEdit className="df-btn__icon" /> Retirer de la vente
        </button>
      )}
      {status !== "ARCHIVED" && (
        <button type="button" className="df-btn" onClick={() => onStatus("ARCHIVED", "Produit archivé")}>
          <Archive className="df-btn__icon" /> Archiver
        </button>
      )}
      {status !== "ACTIVE" && (
        <button type="button" className="df-btn is--primary" onClick={() => onStatus("ACTIVE", "Produit mis en vente")}>
          <Store className="df-btn__icon" /> Mettre en vente
        </button>
      )}
    </>
  );
}

/** Numéros des réservations faites depuis ce navigateur : le service les donne une par une, pas en liste. */
function useSavedReservations(productId: string): [string[], (id: string) => void] {
  const key = `m1:reservations:${productId}`;
  const [ids, setIds] = useState<string[]>([]);
  useEffect(() => {
    try {
      setIds(JSON.parse(localStorage.getItem(key) ?? "[]"));
    } catch {
      setIds([]);
    }
  }, [key]);
  const remember = (id: string) =>
    setIds((before) => {
      const next = before.includes(id) ? before : [id, ...before].slice(0, 20);
      try {
        localStorage.setItem(key, JSON.stringify(next));
      } catch {
        /* stockage refusé : la liste vaut pour cette visite */
      }
      return next;
    });
  return [ids, remember];
}

function Reservations({
  product,
  ids,
  version,
  onRemember,
  onToast,
  onCancelled,
}: {
  product: Product;
  ids: string[];
  version: number;
  onRemember: (id: string) => void;
  onToast: (t: ToastMsg) => void;
  onCancelled: () => void;
}) {
  const [items, setItems] = useState<Reservation[]>([]);
  const [lookup, setLookup] = useState("");
  const [busy, setBusy] = useState(false);
  const [cancelling, setCancelling] = useState<Reservation | null>(null);

  useEffect(() => {
    let alive = true;
    Promise.allSettled(ids.map((id) => products.reservation(product.id, id))).then((results) => {
      if (alive) setItems(results.flatMap((r) => (r.status === "fulfilled" ? [r.value] : [])));
    });
    return () => {
      alive = false;
    };
  }, [ids, product.id, version]);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    try {
      await action();
    } catch (e) {
      onToast({ kind: "error", text: e instanceof ApiError && e.status === 404 ? "Aucune réservation avec ce numéro pour ce produit." : messageOf(e) });
    } finally {
      setBusy(false);
    }
  };
  const variant = (sku: string) => {
    const found = product.variants.find((v) => v.sku === sku);
    return found ? variantLabel(found) : sku;
  };

  return (
    <section data-reveal className="df-card overflow-hidden">
      <div className="flex flex-wrap items-end justify-between gap-4 p-6 pb-4">
        <div>
          <h2 className="df-h-s">Mes réservations</h2>
          <p className="df-small">Le stock vous est gardé jusqu&apos;à la date indiquée.</p>
        </div>
        <form
          className="flex gap-2 w-full sm:w-auto"
          onSubmit={(e) => {
            e.preventDefault();
            if (!lookup.trim()) return;
            run(async () => {
              onRemember((await products.reservation(product.id, lookup)).reservationId);
              setLookup("");
            });
          }}
        >
          <input value={lookup} onChange={(e) => setLookup(e.target.value)} placeholder="Numéro de réservation" aria-label="Numéro de réservation" className="df-input" />
          <button type="submit" disabled={busy || !lookup.trim()} className="df-btn">
            Retrouver
          </button>
        </form>
      </div>
      {items.length === 0 ? (
        <EmptyState icon={ShoppingBasket} title="Aucune réservation" hint="Réservez une variante ci-dessus pour garder du stock pour votre boutique." />
      ) : (
        <div className="overflow-x-auto">
          <table className="df-table">
            <thead>
              <tr>
                <th>Variante</th>
                <th>Statut</th>
                <th>Réservé</th>
                <th>Reste</th>
                <th>Jusqu&apos;au</th>
                <th>
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {items.map((r) => (
                <tr key={r.reservationId}>
                  <td className="font-bold">{variant(r.variantSku)}</td>
                  <td data-label="Statut">
                    <Pill meta={RESERVATION_META[r.status]} />
                  </td>
                  <td data-label="Réservé">{r.reservedQty}</td>
                  <td data-label="Reste">{r.remainingQty}</td>
                  <td data-label="Jusqu'au">{dateTime(r.expiresAt)}</td>
                  <td className="text-right">
                    {r.status === "ACTIVE" && (
                      <button type="button" className="df-btn is--small" onClick={() => setCancelling(r)}>
                        <Undo2 className="df-btn__icon" /> Annuler
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {cancelling && (
        <ConfirmDialog
          title="Annuler cette réservation ?"
          body={`Les ${cancelling.remainingQty} articles restants seront remis en vente pour tous les vendeurs.`}
          confirmLabel="Annuler la réservation"
          cancelLabel="Garder"
          tone="warn"
          busy={busy}
          onClose={() => setCancelling(null)}
          onConfirm={() =>
            run(async () => {
              await products.cancelReservation(product.id, cancelling.reservationId);
              setCancelling(null);
              onCancelled();
            })
          }
        />
      )}
    </section>
  );
}

const SIGN_COLOR = { [1]: "var(--df-aqua)", [-1]: "var(--df-coral)", [0]: "var(--df-text)" };

function Movements({ product, version }: { product: Product; version: number }) {
  const [sku, setSku] = useState("");
  const [page, setPage] = useState(0);
  const { data, error, reload } = useLoad(() => products.movements(product.id, { sku: sku || undefined, page, size: 10 }), { key: [sku, page, version].join("|") });
  return (
    <section data-reveal className="df-card overflow-hidden">
      <div className="flex flex-wrap items-end justify-between gap-4 p-6 pb-3">
        <div>
          <h2 className="df-h-s">Historique du stock</h2>
          <p className="df-small">Entrées, commandes, réservations et corrections.</p>
        </div>
        <div className="w-full sm:w-64">
          <Field label="Variante" id="mv-sku">
            <select
              id="mv-sku"
              value={sku}
              onChange={(e) => {
                setSku(e.target.value);
                setPage(0);
              }}
              className="df-input df-select"
            >
              <option value="">Toutes</option>
              {product.variants.map((v) => (
                <option key={v.sku} value={v.sku}>
                  {variantLabel(v)}
                </option>
              ))}
            </select>
          </Field>
        </div>
      </div>
      {error && (
        <div className="px-6 pb-6">
          <ErrorBanner message={error} onRetry={reload} />
        </div>
      )}
      {data?.content.length === 0 ? (
        <EmptyState icon={Boxes} title="Aucun mouvement" />
      ) : (
        <div className="overflow-x-auto">
          <table className="df-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Mouvement</th>
                <th>Variante</th>
                <th className="!text-right">Quantité</th>
              </tr>
            </thead>
            <tbody>
              {!data && !error && <TableSkeleton columns={4} />}
              {data?.content.map((m) => {
                const meta = MOVEMENT_META[m.type] ?? { label: "Mouvement", pill: "is--neutral", sign: 0 as const };
                const variant = product.variants.find((v) => v.sku === m.variantSku);
                return (
                  <tr key={m.id}>
                    <td className="text-[var(--df-muted)]">{dateTime(m.createdAt)}</td>
                    <td data-label="Mouvement">
                      <Pill meta={meta} />
                    </td>
                    <td data-label="Variante">{variant ? variantLabel(variant) : m.variantSku}</td>
                    <td data-label="Quantité" className="text-right font-bold" style={{ color: SIGN_COLOR[meta.sign] }}>
                      {meta.sign > 0 ? "+" : meta.sign < 0 ? "−" : ""}
                      {Math.abs(m.quantity)}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      {data && data.totalPages > 1 && <Pager page={data.page + 1} pages={data.totalPages} total={plural(data.totalElements, "mouvement")} onPage={(p) => setPage(p - 1)} />}
    </section>
  );
}
