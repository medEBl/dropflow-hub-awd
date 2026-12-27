"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { Archive, ArrowLeft, CheckCircle2, ChevronLeft, ChevronRight, FileEdit, Pencil, Plus, ScanSearch, ShoppingBasket, Undo2, Warehouse, X } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { dateTime, ErrorBanner, Skeleton, Toast, type ToastMsg } from "@/components/m2/ui";
import {
  can,
  M1Error,
  MOVEMENT_META,
  products,
  stockLevel,
  type Movement,
  type Page,
  type Product,
  type ProductStatus,
  type Reservation,
  type Variant,
} from "@/lib/m1";
import { AddVariantDialog, EditProductDialog, EditVariantDialog, ReserveDialog, StockDialog } from "./Dialogs";
import { Attrs, MovementBadge, ProductImage, ProductStatusBadge, ReservationBadge, StockBadge, StockBar } from "./ui";

type Dialog =
  | { type: "edit" }
  | { type: "addVariant" }
  | { type: "editVariant"; variant: Variant }
  | { type: "restock"; variant: Variant }
  | { type: "set"; variant: Variant }
  | { type: "reserve"; variant: Variant }
  | null;

const money = (n: number, currency: string) => `${n.toLocaleString("fr-FR", { minimumFractionDigits: 2, maximumFractionDigits: 3 })} ${currency}`;

/** Une fiche produit : variantes et stock, statut, réservations, journal des mouvements, selon le rôle. */
export default function ProductDetail({ id, roles }: { id: string; roles: string[] }) {
  const manage = can.manage(roles);
  const reserve = can.reserve(roles);
  const [product, setProduct] = useState<Product | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [version, setVersion] = useState(0);
  const [resIds, setResIds] = useState<string[]>([]);

  const storeKey = `m1:reservations:${id}`;
  useEffect(() => {
    try {
      setResIds(JSON.parse(localStorage.getItem(storeKey) ?? "[]"));
    } catch {
      setResIds([]);
    }
  }, [storeKey]);
  const rememberReservation = (reservationId: string) =>
    setResIds((ids) => {
      const next = ids.includes(reservationId) ? ids : [reservationId, ...ids].slice(0, 20);
      try {
        localStorage.setItem(storeKey, JSON.stringify(next));
      } catch {
        /* stockage refusé : la liste reste valable pour cette visite */
      }
      return next;
    });

  const load = useCallback(async () => {
    try {
      setProduct(await products.get(id));
      setError(null);
    } catch (e) {
      setError(e instanceof M1Error && e.status === 404 ? "Ce produit n'existe pas, ou il ne vous est pas visible." : e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  /** Après une action réussie : message, rechargement de la fiche et du journal. */
  const changed = async (text: string) => {
    setDialog(null);
    setToast({ kind: "success", text });
    setVersion((v) => v + 1);
    await load();
  };

  const act = async (run: () => Promise<unknown>, done: string) => {
    try {
      await run();
      await changed(done);
    } catch (e) {
      setToast({ kind: "error", text: e instanceof Error ? e.message : "Erreur inattendue" });
    }
  };

  const root = useEnter<HTMLDivElement>();
  const active = product?.status === "ACTIVE";

  return (
    <div ref={root} className="flex flex-col gap-[2.5em] pt-[2em]">
      <Link href="/products" className="df-textlink inline-flex items-center gap-[0.5em] w-fit">
        <ArrowLeft className="w-[1em] h-[1em]" /> Tout le catalogue
      </Link>

      {error && <ErrorBanner message={error} onRetry={load} />}
      {!product && !error && <Skeleton className="h-[24em]" />}

      {product && (
        <>
          <header data-reveal className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1.5em]">
            <div className="flex flex-col gap-[1em] min-w-0">
              <span className="df-eyebrow is--aqua">Produit · {product.id}</span>
              <h1 className="df-h-xl">{product.name}</h1>
              <div className="flex flex-wrap gap-[0.5em]">
                <ProductStatusBadge status={product.status} />
                {product.category && <span className="df-pill is--neutral">{product.category}</span>}
                {product.brand && <span className="df-pill is--neutral">{product.brand}</span>}
              </div>
            </div>
            {manage && (
              <div className="flex flex-wrap gap-[0.5em] shrink-0">
                <button className="df-btn is--ghost" onClick={() => setDialog({ type: "edit" })}>
                  <Pencil className="df-btn__icon" />
                  <RollLabel>Modifier</RollLabel>
                </button>
                <StatusButtons status={product.status} onChange={(s, msg) => act(() => products.setStatus(product.id, s), msg)} />
              </div>
            )}
          </header>

          {product.status !== "ACTIVE" && (
            <p data-reveal className="df-small" style={{ color: "var(--df-amber)" }}>
              {product.status === "DRAFT"
                ? "Brouillon : seul son fournisseur le voit. Publiez-le pour l'ouvrir aux marchands."
                : "Archivé : retiré du catalogue, il ne peut plus être réservé (PRODUCT_NOT_ACTIVE)."}
            </p>
          )}

          <section data-reveal className="df-card p-[2em] flex flex-col gap-[1.5em]">
            <div className="flex items-center justify-between gap-[1em]">
              <h2 className="df-h-s">Variantes et stock</h2>
              {manage && (
                <button className="df-btn is--ghost is--small" onClick={() => setDialog({ type: "addVariant" })}>
                  <Plus className="df-btn__icon" />
                  <RollLabel>Ajouter une variante</RollLabel>
                </button>
              )}
            </div>
            <div className="overflow-x-auto -mx-[0.5em]">
              <table className="df-table">
                <thead>
                  <tr>
                    <th>SKU</th>
                    <th>Attributs</th>
                    <th>Prix de gros</th>
                    <th>Stock {manage ? "(dispo / physique)" : "disponible"}</th>
                    {manage && <th>Réservé</th>}
                    {manage && <th>Seuil bas</th>}
                    <th>État</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {product.variants.map((v) => (
                    <tr key={v.sku}>
                      <td className="df-mono">{v.sku}</td>
                      <td>
                        <Attrs attributes={v.attributes} />
                      </td>
                      <td className="df-mono">{money(v.wholesalePrice, product.currency)}</td>
                      <td>
                        <StockBar v={v} />
                      </td>
                      {manage && <td className="df-mono">{v.reservedStock ?? "—"}</td>}
                      {manage && <td className="df-mono">{v.lowStockThreshold ?? "—"}</td>}
                      <td>
                        <div className="flex flex-wrap items-center gap-[0.375em]">
                          <StockBadge level={stockLevel(v)} />
                          {!v.active && <span className="df-pill is--neutral">Inactive</span>}
                        </div>
                      </td>
                      <td>
                        <div className="m1-actions">
                          {reserve && (
                            <button
                              className="df-btn is--primary is--small"
                              disabled={!active || !v.active}
                              title={!active ? "Produit non actif" : !v.active ? "Variante inactive" : "Réserver du stock"}
                              onClick={() => setDialog({ type: "reserve", variant: v })}
                            >
                              <ShoppingBasket className="df-btn__icon" />
                              <RollLabel>Réserver</RollLabel>
                            </button>
                          )}
                          {manage && (
                            <>
                              <button className="df-btn is--ghost is--small" onClick={() => setDialog({ type: "restock", variant: v })}>
                                <Warehouse className="df-btn__icon" />
                                <RollLabel>Réappro.</RollLabel>
                              </button>
                              <button className="df-btn is--ghost is--small" onClick={() => setDialog({ type: "set", variant: v })}>
                                <ScanSearch className="df-btn__icon" />
                                <RollLabel>Inventaire</RollLabel>
                              </button>
                              <button className="df-iconbtn" aria-label={`Modifier ${v.sku}`} title="Modifier la variante" onClick={() => setDialog({ type: "editVariant", variant: v })}>
                                <Pencil className="w-[1em] h-[1em]" />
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
            {!manage && <p className="df-small">Le stock physique et réservé n&apos;est visible que du fournisseur propriétaire et de l&apos;administrateur ; vous voyez le stock disponible à la réservation.</p>}
          </section>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-[0.75em]">
            <section data-reveal className="df-card lg:col-span-5 p-[2em] flex flex-col gap-[1.5em]">
              <h2 className="df-h-s">Informations</h2>
              {product.imageUrl && <ProductImage url={product.imageUrl} alt={product.name} size="lg" />}
              <dl className="m1-kv">
                <dt>Description</dt>
                <dd>{product.description || "—"}</dd>
                <dt>Marque</dt>
                <dd>{product.brand || "—"}</dd>
                <dt>Catégorie</dt>
                <dd>{product.category || "—"}</dd>
                <dt>Devise</dt>
                <dd className="df-mono">{product.currency}</dd>
                <dt>Fournisseur</dt>
                <dd className="df-mono">{product.supplierId}</dd>
                <dt>Créé le</dt>
                <dd>{dateTime(product.createdAt)}</dd>
                <dt>Mis à jour</dt>
                <dd>{dateTime(product.updatedAt)}</dd>
              </dl>
            </section>

            <ReservationsPanel product={product} roles={roles} ids={resIds} version={version} onRemember={rememberReservation} onToast={setToast} onChanged={() => changed("Réservation annulée : le stock est remonté")} />
          </div>

          {manage && <MovementsPanel product={product} version={version} />}
        </>
      )}

      {product && dialog?.type === "edit" && <EditProductDialog product={product} onClose={() => setDialog(null)} onDone={() => changed("Produit modifié")} />}
      {product && dialog?.type === "addVariant" && <AddVariantDialog product={product} onClose={() => setDialog(null)} onDone={() => changed("Variante ajoutée")} />}
      {product && dialog?.type === "editVariant" && <EditVariantDialog product={product} variant={dialog.variant} onClose={() => setDialog(null)} onDone={() => changed("Variante modifiée")} />}
      {product && (dialog?.type === "restock" || dialog?.type === "set") && (
        <StockDialog
          product={product}
          variant={dialog.variant}
          mode={dialog.type}
          onClose={() => setDialog(null)}
          onDone={(r) => changed(dialog.type === "restock" ? (r.duplicate ? "Référence déjà traitée : rien n'a été ajouté" : `Stock mis à jour : ${r.physicalStock} en stock physique`) : `Inventaire enregistré : ${r.physicalStock} en stock physique`)}
        />
      )}
      {product && dialog?.type === "reserve" && (
        <ReserveDialog
          product={product}
          variant={dialog.variant}
          roles={roles}
          onClose={() => setDialog(null)}
          onDone={(r) => {
            rememberReservation(r.reservationId);
            changed(`Réservation ${r.reservationId} créée : ${r.reservedQty} × ${r.variantSku}`);
          }}
        />
      )}

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** Boutons de changement de statut selon l'état actuel (DRAFT → ACTIVE → ARCHIVED, et retour). */
function StatusButtons({ status, onChange }: { status: ProductStatus; onChange: (s: ProductStatus, message: string) => void }) {
  return (
    <>
      {status !== "ACTIVE" && (
        <button className="df-btn is--primary" onClick={() => onChange("ACTIVE", status === "DRAFT" ? "Produit publié" : "Produit réactivé")}>
          <CheckCircle2 className="df-btn__icon" />
          <RollLabel>{status === "DRAFT" ? "Publier" : "Réactiver"}</RollLabel>
        </button>
      )}
      {status === "ACTIVE" && (
        <button className="df-btn is--ghost" onClick={() => onChange("DRAFT", "Produit repassé en brouillon")}>
          <FileEdit className="df-btn__icon" />
          <RollLabel>Brouillon</RollLabel>
        </button>
      )}
      {status !== "ARCHIVED" && (
        <button className="df-btn is--ghost" onClick={() => onChange("ARCHIVED", "Produit archivé")}>
          <Archive className="df-btn__icon" />
          <RollLabel>Archiver</RollLabel>
        </button>
      )}
    </>
  );
}

// ---------------------------------------------------------------------------- réservations
function ReservationsPanel({
  product,
  roles,
  ids,
  version,
  onRemember,
  onToast,
  onChanged,
}: {
  product: Product;
  roles: string[];
  ids: string[];
  version: number;
  onRemember: (id: string) => void;
  onToast: (t: ToastMsg) => void;
  onChanged: () => void;
}) {
  const [items, setItems] = useState<Reservation[]>([]);
  const [lookup, setLookup] = useState("");
  const [busy, setBusy] = useState(false);
  const [confirming, setConfirming] = useState<string | null>(null);
  const cancellable = can.reserve(roles);

  useEffect(() => {
    let alive = true;
    Promise.allSettled(ids.map((rid) => products.reservation(product.id, rid))).then((results) => {
      if (!alive) return;
      setItems(results.flatMap((r) => (r.status === "fulfilled" ? [r.value] : [])));
    });
    return () => {
      alive = false;
    };
  }, [ids, product.id, version]);

  const find = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!lookup.trim()) return;
    setBusy(true);
    try {
      const found = await products.reservation(product.id, lookup);
      onRemember(found.reservationId);
      setLookup("");
    } catch (err) {
      onToast({ kind: "error", text: err instanceof M1Error && err.status === 404 ? "Aucune réservation avec cet identifiant sur ce produit." : err instanceof Error ? err.message : "Erreur inattendue" });
    } finally {
      setBusy(false);
    }
  };

  const cancel = async (r: Reservation) => {
    try {
      await products.cancelReservation(product.id, r.reservationId);
      setConfirming(null);
      onChanged();
    } catch (err) {
      onToast({ kind: "error", text: err instanceof Error ? err.message : "Erreur inattendue" });
    }
  };

  return (
    <section data-reveal className="df-card lg:col-span-7 p-[2em] flex flex-col gap-[1.25em]">
      <h2 className="df-h-s">Réservations</h2>
      <form onSubmit={find} className="flex gap-[0.5em]">
        <input value={lookup} onChange={(e) => setLookup(e.target.value)} placeholder="res_…  (identifiant d'une réservation)" className="df-input df-mono" aria-label="Identifiant de réservation" />
        <button type="submit" disabled={busy} className="df-btn is--ghost shrink-0">
          <RollLabel>Consulter</RollLabel>
        </button>
      </form>

      {items.length === 0 ? (
        <p className="df-small">
          Aucune réservation suivie. M1 n&apos;expose pas de liste : celles que vous créez depuis ce navigateur apparaissent ici, les autres se retrouvent par leur identifiant.
        </p>
      ) : (
        <ul className="flex flex-col gap-[0.75em]">
          {items.map((r) => (
            <li key={r.reservationId} className="flex flex-col gap-[0.75em] rounded-[0.75em] border border-[var(--df-line)] p-[1em]">
              <div className="flex flex-wrap items-center justify-between gap-[0.5em]">
                <span className="df-mono text-[0.875em]">{r.reservationId}</span>
                <ReservationBadge status={r.status} />
              </div>
              <div className="df-small flex flex-wrap gap-x-[1.5em] gap-y-[0.25em]">
                <span>
                  <span className="df-mono">{r.variantSku}</span> · marchand <span className="df-mono">{r.merchantId}</span>
                </span>
                <span>
                  réservé <span className="df-mono">{r.reservedQty}</span> · consommé <span className="df-mono">{r.consumedQty}</span> · libéré <span className="df-mono">{r.releasedQty}</span> · reste{" "}
                  <span className="df-mono">{r.remainingQty}</span>
                </span>
                <span>expire le {dateTime(r.expiresAt)}</span>
              </div>
              {cancellable && r.status === "ACTIVE" && (
                <div className="flex justify-end gap-[0.5em]">
                  {confirming === r.reservationId ? (
                    <>
                      <button className="df-btn is--ghost is--small" onClick={() => setConfirming(null)}>
                        <X className="df-btn__icon" /> Garder
                      </button>
                      <button className="df-btn is--warn is--small" onClick={() => cancel(r)}>
                        <RollLabel>Confirmer l&apos;annulation</RollLabel>
                      </button>
                    </>
                  ) : (
                    <button className="df-btn is--ghost is--small" onClick={() => setConfirming(r.reservationId)}>
                      <Undo2 className="df-btn__icon" />
                      <RollLabel>Annuler et libérer le stock</RollLabel>
                    </button>
                  )}
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

// ---------------------------------------------------------------------------- journal des mouvements
function MovementsPanel({ product, version }: { product: Product; version: number }) {
  const [sku, setSku] = useState("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<Movement> | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => setPage(0), [sku]);

  const load = useCallback(async () => {
    try {
      setData(await products.movements(product.id, { sku: sku || undefined, page, size: 10 }));
      setError(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [product.id, sku, page]);

  useEffect(() => {
    load();
  }, [load, version]);

  return (
    <section data-reveal className="df-card p-[2em] flex flex-col gap-[1.25em]">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-[1em]">
        <div className="flex flex-col gap-[0.375em]">
          <h2 className="df-h-s">Journal des mouvements de stock</h2>
          <span className="df-small">Du plus récent au plus ancien : réservations, déductions, réapprovisionnements, corrections.</span>
        </div>
        <select value={sku} onChange={(e) => setSku(e.target.value)} className="df-input m1-select sm:w-[14em]" aria-label="Variante">
          <option value="">Toutes les variantes</option>
          {product.variants.map((v) => (
            <option key={v.sku} value={v.sku}>
              {v.sku}
            </option>
          ))}
        </select>
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}
      {!data && !error && <Skeleton className="h-[12em]" />}
      {data && data.content.length === 0 && <p className="df-small">Aucun mouvement enregistré.</p>}

      {data && data.content.length > 0 && (
        <div className="overflow-x-auto -mx-[0.5em]">
          <table className="df-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Mouvement</th>
                <th>SKU</th>
                <th>Quantité</th>
                <th>Référence</th>
                <th>Acteur</th>
              </tr>
            </thead>
            <tbody>
              {data.content.map((m) => {
                const sign = MOVEMENT_META[m.type]?.sign ?? 0;
                return (
                  <tr key={m.id}>
                    <td className="df-small whitespace-nowrap">{dateTime(m.createdAt)}</td>
                    <td>
                      <MovementBadge type={m.type} />
                    </td>
                    <td className="df-mono">{m.variantSku}</td>
                    <td className="df-mono" style={{ color: sign > 0 ? "var(--df-aqua)" : sign < 0 ? "var(--df-coral)" : undefined }}>
                      {sign > 0 ? "+" : sign < 0 ? "−" : ""}
                      {Math.abs(m.quantity)}
                    </td>
                    <td className="df-mono df-small">{m.reservationId || m.referenceId || "—"}</td>
                    <td className="df-small">{m.actor || "—"}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {data && data.totalPages > 1 && (
        <div className="flex items-center justify-between gap-[1em]">
          <span className="df-small">
            Page {data.page + 1} sur {data.totalPages} · {data.totalElements} mouvements
          </span>
          <div className="flex gap-[0.5em]">
            <button className="df-btn is--ghost is--small" disabled={page <= 0} onClick={() => setPage(page - 1)}>
              <ChevronLeft className="df-btn__icon" /> Plus récents
            </button>
            <button className="df-btn is--ghost is--small" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>
              Plus anciens <ChevronRight className="df-btn__icon" />
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
