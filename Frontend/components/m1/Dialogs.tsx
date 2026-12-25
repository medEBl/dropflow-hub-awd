"use client";

import { useRef, useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import {
  can,
  CURRENCIES,
  products,
  type Product,
  type Reservation,
  type StockResult,
  type Variant,
  type VariantInput,
} from "@/lib/m1";
import { Field, Modal, ProductImage } from "./ui";

/** Exécute l'appel d'une boîte de dialogue : gère l'état « en cours », l'erreur affichée dans la fenêtre, et la fermeture. */
function useSubmit<T>(run: () => Promise<T>, done: (result: T) => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const submit = async () => {
    setBusy(true);
    setError(null);
    try {
      done(await run());
    } catch (e) {
      setError(e instanceof Error ? e.message : "Erreur inattendue");
    } finally {
      setBusy(false);
    }
  };
  return { busy, error, submit };
}

const num = (value: string) => (value.trim() === "" ? undefined : Number(value));

// ---------------------------------------------------------------------------- variantes (saisie)
interface VariantDraft {
  sku: string;
  size: string;
  color: string;
  price: string;
  stock: string;
  threshold: string;
}

const emptyDraft = (): VariantDraft => ({ sku: "", size: "", color: "", price: "", stock: "0", threshold: "10" });

function draftToInput(d: VariantDraft): VariantInput {
  const attributes: Record<string, string> = {};
  if (d.size.trim()) attributes.size = d.size.trim();
  if (d.color.trim()) attributes.color = d.color.trim();
  return {
    sku: d.sku.trim(),
    attributes: Object.keys(attributes).length ? attributes : undefined,
    wholesalePrice: Number(d.price),
    initialStock: num(d.stock),
    lowStockThreshold: num(d.threshold),
  };
}

function VariantFields({
  draft,
  onChange,
  onRemove,
  idPrefix,
}: {
  draft: VariantDraft;
  onChange: (next: VariantDraft) => void;
  onRemove?: () => void;
  idPrefix: string;
}) {
  const set = (key: keyof VariantDraft) => (e: React.ChangeEvent<HTMLInputElement>) => onChange({ ...draft, [key]: e.target.value });
  return (
    <div className="m1-variant-row">
      <Field label="SKU" id={`${idPrefix}-sku`}>
        <input id={`${idPrefix}-sku`} required maxLength={64} value={draft.sku} onChange={set("sku")} placeholder="HOOD-BLK-M" className="df-input df-mono" />
      </Field>
      <Field label="Taille" id={`${idPrefix}-size`}>
        <input id={`${idPrefix}-size`} maxLength={30} value={draft.size} onChange={set("size")} placeholder="M" className="df-input" />
      </Field>
      <Field label="Couleur" id={`${idPrefix}-color`}>
        <input id={`${idPrefix}-color`} maxLength={30} value={draft.color} onChange={set("color")} placeholder="Noir" className="df-input" />
      </Field>
      <Field label="Prix de gros" id={`${idPrefix}-price`}>
        <input id={`${idPrefix}-price`} required type="number" min={0} step="0.001" value={draft.price} onChange={set("price")} placeholder="34.5" className="df-input df-mono" />
      </Field>
      <Field label="Stock initial" id={`${idPrefix}-stock`}>
        <input id={`${idPrefix}-stock`} type="number" min={0} max={10000000} value={draft.stock} onChange={set("stock")} className="df-input df-mono" />
      </Field>
      {onRemove ? (
        <button type="button" onClick={onRemove} className="df-iconbtn" aria-label="Retirer cette variante" title="Retirer">
          <Trash2 className="w-[1em] h-[1em]" />
        </button>
      ) : (
        <span />
      )}
      <div className="col-span-full">
        <Field label="Seuil de stock bas" id={`${idPrefix}-threshold`} hint="En dessous, M1 publie une alerte STOCK_LOW_ALERT sur RabbitMQ.">
          <input id={`${idPrefix}-threshold`} type="number" min={0} max={10000000} value={draft.threshold} onChange={set("threshold")} className="df-input df-mono w-[10em]" />
        </Field>
      </div>
    </div>
  );
}

/** Champ « Image (lien) » commun à la publication et à la modification, avec un aperçu dès que le lien semble complet. */
function ImageUrlField({ id, value, onChange }: { id: string; value: string; onChange: (v: string) => void }) {
  const looksComplete = /^https?:\/\/[^\s/]+\.[^\s/]+\S*$/.test(value.trim());
  return (
    <Field label="Image (lien)" id={id} hint="Lien https:// vers une photo du produit. Laisser vide : aucune image.">
      <div className="flex items-center gap-[0.75em]">
        <input
          id={id}
          type="url"
          maxLength={2000}
          pattern="https?://\S+"
          title="Un lien commençant par http:// ou https://, sans espace"
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder="https://…/hoodie-boxy.jpg"
          className="df-input df-mono"
        />
        {looksComplete && <ProductImage url={value.trim()} />}
      </div>
    </Field>
  );
}

// ---------------------------------------------------------------------------- publier un produit
export function PublishProductDialog({ roles, onClose, onCreated }: { roles: string[]; onClose: () => void; onCreated: (p: Product) => void }) {
  const admin = can.isAdmin(roles);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [brand, setBrand] = useState("");
  const [imageUrl, setImageUrl] = useState("");
  const [category, setCategory] = useState("");
  const [currency, setCurrency] = useState("TND");
  const [supplierId, setSupplierId] = useState("");
  const [publish, setPublish] = useState(true);
  const [drafts, setDrafts] = useState<VariantDraft[]>([emptyDraft()]);

  const { busy, error, submit } = useSubmit(
    () =>
      products.create({
        name: name.trim(),
        description: description.trim() || undefined,
        brand: brand.trim() || undefined,
        imageUrl: imageUrl.trim() || undefined,
        category: category.trim() || undefined,
        currency,
        supplierId: admin ? supplierId.trim() || undefined : undefined,
        publish,
        variants: drafts.map(draftToInput),
      }),
    onCreated
  );

  return (
    <Modal eyebrow="Nouveau produit" title="Publier un produit" submitLabel={publish ? "Publier" : "Enregistrer le brouillon"} busy={busy} error={error} wide onClose={onClose} onSubmit={submit}>
      <Field label="Nom" id="p-name">
        <input id="p-name" required autoFocus maxLength={200} value={name} onChange={(e) => setName(e.target.value)} placeholder="Hoodie Boxy" className="df-input" />
      </Field>
      <div className="grid grid-cols-2 gap-[1em]">
        <Field label="Marque" id="p-brand">
          <input id="p-brand" maxLength={100} value={brand} onChange={(e) => setBrand(e.target.value)} placeholder="Dropwear" className="df-input" />
        </Field>
        <Field label="Catégorie" id="p-category">
          <input id="p-category" maxLength={100} value={category} onChange={(e) => setCategory(e.target.value)} placeholder="HOODIE" className="df-input" />
        </Field>
      </div>
      <Field label="Description" id="p-description">
        <textarea id="p-description" maxLength={4000} rows={3} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Hoodie coton épais, coupe oversize." className="df-input" />
      </Field>
      <ImageUrlField id="p-image" value={imageUrl} onChange={setImageUrl} />
      <div className="grid grid-cols-2 gap-[1em]">
        <Field label="Devise" id="p-currency">
          <select id="p-currency" value={currency} onChange={(e) => setCurrency(e.target.value)} className="df-input m1-select">
            {CURRENCIES.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </Field>
        {admin ? (
          <Field label="Fournisseur (identifiant)" id="p-supplier" hint="Un ADMIN publie pour le compte d'un fournisseur.">
            <input id="p-supplier" required maxLength={100} value={supplierId} onChange={(e) => setSupplierId(e.target.value)} className="df-input df-mono" />
          </Field>
        ) : (
          <Field label="Fournisseur" id="p-supplier-self">
            <input id="p-supplier-self" disabled value="Vous (pris de votre connexion)" className="df-input" />
          </Field>
        )}
      </div>

      <div className="flex flex-col gap-[1em]">
        <div className="flex items-center justify-between">
          <span className="df-label !mb-0">Variantes</span>
          <button type="button" onClick={() => setDrafts([...drafts, emptyDraft()])} className="df-btn is--ghost is--small">
            <Plus className="df-btn__icon" /> Ajouter une variante
          </button>
        </div>
        {drafts.map((d, i) => (
          <VariantFields
            key={i}
            idPrefix={`v${i}`}
            draft={d}
            onChange={(next) => setDrafts(drafts.map((x, j) => (j === i ? next : x)))}
            onRemove={drafts.length > 1 ? () => setDrafts(drafts.filter((_, j) => j !== i)) : undefined}
          />
        ))}
      </div>

      <label className="m1-check">
        <input type="checkbox" checked={publish} onChange={(e) => setPublish(e.target.checked)} />
        Publier tout de suite (sinon le produit reste un brouillon, visible de vous seul)
      </label>
    </Modal>
  );
}

// ---------------------------------------------------------------------------- ajouter une variante
export function AddVariantDialog({ product, onClose, onDone }: { product: Product; onClose: () => void; onDone: (p: Product) => void }) {
  const [draft, setDraft] = useState<VariantDraft>(emptyDraft());
  const { busy, error, submit } = useSubmit(() => products.addVariant(product.id, draftToInput(draft)), onDone);
  return (
    <Modal eyebrow={product.name} title="Ajouter une variante" submitLabel="Ajouter" busy={busy} error={error} wide onClose={onClose} onSubmit={submit}>
      <VariantFields idPrefix="add" draft={draft} onChange={setDraft} />
    </Modal>
  );
}

// ---------------------------------------------------------------------------- modifier le produit
export function EditProductDialog({ product, onClose, onDone }: { product: Product; onClose: () => void; onDone: (p: Product) => void }) {
  const [name, setName] = useState(product.name);
  const [description, setDescription] = useState(product.description ?? "");
  const [brand, setBrand] = useState(product.brand ?? "");
  const [imageUrl, setImageUrl] = useState(product.imageUrl ?? "");
  const [category, setCategory] = useState(product.category ?? "");
  const { busy, error, submit } = useSubmit(
    // imageUrl vide = retirer l'image (M1 traite la chaîne vide comme « pas d'image »)
    () => products.update(product.id, { name: name.trim(), description, brand, imageUrl: imageUrl.trim(), category }),
    onDone
  );
  return (
    <Modal eyebrow={product.id} title="Modifier le produit" submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label="Nom" id="e-name">
        <input id="e-name" required autoFocus maxLength={200} value={name} onChange={(e) => setName(e.target.value)} className="df-input" />
      </Field>
      <div className="grid grid-cols-2 gap-[1em]">
        <Field label="Marque" id="e-brand">
          <input id="e-brand" maxLength={100} value={brand} onChange={(e) => setBrand(e.target.value)} className="df-input" />
        </Field>
        <Field label="Catégorie" id="e-category">
          <input id="e-category" maxLength={100} value={category} onChange={(e) => setCategory(e.target.value)} className="df-input" />
        </Field>
      </div>
      <Field label="Description" id="e-description">
        <textarea id="e-description" maxLength={4000} rows={4} value={description} onChange={(e) => setDescription(e.target.value)} className="df-input" />
      </Field>
      <ImageUrlField id="e-image" value={imageUrl} onChange={setImageUrl} />
    </Modal>
  );
}

// ---------------------------------------------------------------------------- modifier une variante
export function EditVariantDialog({ product, variant, onClose, onDone }: { product: Product; variant: Variant; onClose: () => void; onDone: (p: Product) => void }) {
  const [price, setPrice] = useState(String(variant.wholesalePrice));
  const [threshold, setThreshold] = useState(String(variant.lowStockThreshold ?? 0));
  const [active, setActive] = useState(variant.active);
  const { busy, error, submit } = useSubmit(
    () => products.updateVariant(product.id, variant.sku, { wholesalePrice: num(price), lowStockThreshold: num(threshold), active }),
    onDone
  );
  return (
    <Modal eyebrow={variant.sku} title="Modifier la variante" submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid grid-cols-2 gap-[1em]">
        <Field label={`Prix de gros (${product.currency})`} id="ev-price">
          <input id="ev-price" required autoFocus type="number" min={0} step="0.001" value={price} onChange={(e) => setPrice(e.target.value)} className="df-input df-mono" />
        </Field>
        <Field label="Seuil de stock bas" id="ev-threshold">
          <input id="ev-threshold" type="number" min={0} max={10000000} value={threshold} onChange={(e) => setThreshold(e.target.value)} className="df-input df-mono" />
        </Field>
      </div>
      <label className="m1-check">
        <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
        Variante active (une variante inactive n&apos;est plus réservable)
      </label>
    </Modal>
  );
}

// ---------------------------------------------------------------------------- réapprovisionner / corriger le stock
export function StockDialog({
  product,
  variant,
  mode,
  onClose,
  onDone,
}: {
  product: Product;
  variant: Variant;
  mode: "restock" | "set";
  onClose: () => void;
  onDone: (r: StockResult) => void;
}) {
  const [quantity, setQuantity] = useState(mode === "restock" ? "10" : String(variant.physicalStock ?? 0));
  const [reference, setReference] = useState("");
  const { busy, error, submit } = useSubmit(
    () =>
      mode === "restock"
        ? products.restock(product.id, { variantSku: variant.sku, quantity: Number(quantity), referenceId: reference.trim() || undefined })
        : products.setStock(product.id, { variantSku: variant.sku, physicalStock: Number(quantity) }),
    onDone
  );
  return (
    <Modal
      eyebrow={variant.sku}
      title={mode === "restock" ? "Réapprovisionner" : "Corriger le stock physique"}
      submitLabel={mode === "restock" ? "Ajouter au stock" : "Fixer le stock"}
      busy={busy}
      error={error}
      onClose={onClose}
      onSubmit={submit}
    >
      <p className="df-small">
        Stock actuel : <span className="df-mono">{variant.physicalStock ?? "—"}</span> physique · <span className="df-mono">{variant.reservedStock ?? "—"}</span> réservé ·{" "}
        <span className="df-mono">{variant.availableStock ?? "—"}</span> disponible
      </p>
      <Field
        label={mode === "restock" ? "Quantité à ajouter" : "Nouveau stock physique"}
        id="s-qty"
        hint={mode === "set" ? "Refusé si la valeur est inférieure au stock déjà réservé (inventaire)." : undefined}
      >
        <input id="s-qty" required autoFocus type="number" min={mode === "restock" ? 1 : 0} max={10000000} value={quantity} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setQuantity(e.target.value)} className="df-input df-mono" />
      </Field>
      {mode === "restock" && (
        <Field label="Référence (facultatif)" id="s-ref" hint="Avec une référence, rejouer la même requête n'ajoute rien : le réapprovisionnement est idempotent.">
          <input id="s-ref" maxLength={100} value={reference} onChange={(e) => setReference(e.target.value)} placeholder="BL-2026-0412" className="df-input df-mono" />
        </Field>
      )}
    </Modal>
  );
}

// ---------------------------------------------------------------------------- réserver du stock
export function ReserveDialog({
  product,
  variant,
  roles,
  onClose,
  onDone,
}: {
  product: Product;
  variant: Variant;
  roles: string[];
  onClose: () => void;
  onDone: (r: Reservation) => void;
}) {
  const admin = can.isAdmin(roles);
  const [qty, setQty] = useState("1");
  const [hours, setHours] = useState("48");
  const [merchantId, setMerchantId] = useState("");
  /** Une clé par ouverture de la fenêtre : un double clic ou un rejeu réseau ne crée qu'une réservation. */
  const key = useRef(typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : String(Date.now()));
  const { busy, error, submit } = useSubmit(
    () =>
      products.reserve(
        product.id,
        { variantSku: variant.sku, reservedQty: Number(qty), durationHours: num(hours), merchantId: admin ? merchantId.trim() || undefined : undefined },
        key.current
      ),
    onDone
  );
  return (
    <Modal eyebrow={`${product.name} · ${variant.sku}`} title="Réserver du stock" submitLabel="Réserver" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <p className="df-small">
        Disponible : <span className="df-mono">{variant.availableStock ?? "—"}</span>. Le stock réservé est verrouillé pour vous ; sans consommation il est restitué à l&apos;expiration.
      </p>
      <div className="grid grid-cols-2 gap-[1em]">
        <Field label="Quantité" id="r-qty">
          <input id="r-qty" required autoFocus type="number" min={1} max={1000000} value={qty} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setQty(e.target.value)} className="df-input df-mono" />
        </Field>
        <Field label="Durée (heures)" id="r-hours" hint="48 h par défaut, 8 760 h au plus.">
          <input id="r-hours" type="number" min={1} max={8760} value={hours} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setHours(e.target.value)} className="df-input df-mono" />
        </Field>
      </div>
      {admin && (
        <Field label="Marchand (identifiant)" id="r-merchant" hint="Un ADMIN réserve pour le compte d'un marchand.">
          <input id="r-merchant" required maxLength={100} value={merchantId} onChange={(e) => setMerchantId(e.target.value)} className="df-input df-mono" />
        </Field>
      )}
    </Modal>
  );
}
