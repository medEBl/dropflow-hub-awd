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
import { useSubmit } from "@/components/ui/hooks";
import { Field, Modal } from "@/components/ui/kit";
import { OwnerField } from "@/components/ui/people";
import type { CurrentUser } from "@/lib/roles";
import { ProductImage, variantLabel } from "./ui";

const num = (value: string) => (value.trim() === "" ? undefined : Number(value));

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
    <div className="df-variant-row">
      <Field label="Référence" id={`${idPrefix}-sku`}>
        <input id={`${idPrefix}-sku`} required maxLength={64} value={draft.sku} onChange={set("sku")} placeholder="HOODIE-NOIR-M" className="df-input" />
      </Field>
      <Field label="Taille" id={`${idPrefix}-size`}>
        <input id={`${idPrefix}-size`} maxLength={30} value={draft.size} onChange={set("size")} placeholder="M" className="df-input" />
      </Field>
      <Field label="Couleur" id={`${idPrefix}-color`}>
        <input id={`${idPrefix}-color`} maxLength={30} value={draft.color} onChange={set("color")} placeholder="Noir" className="df-input" />
      </Field>
      <Field label="Prix de gros" id={`${idPrefix}-price`}>
        <input id={`${idPrefix}-price`} required type="number" min={0} step="0.001" value={draft.price} onChange={set("price")} placeholder="34.5" className="df-input" />
      </Field>
      <Field label="Stock" id={`${idPrefix}-stock`}>
        <input id={`${idPrefix}-stock`} type="number" min={0} max={10000000} value={draft.stock} onChange={set("stock")} className="df-input" />
      </Field>
      {onRemove ? (
        <button type="button" onClick={onRemove} className="df-iconbtn" aria-label="Retirer cette variante" title="Retirer">
          <Trash2 className="w-4 h-4" />
        </button>
      ) : (
        <span />
      )}
      <div className="col-span-full">
        <Field label="Alerte de stock faible" id={`${idPrefix}-threshold`} hint="Vous êtes prévenu quand il reste moins que cette quantité.">
          <input id={`${idPrefix}-threshold`} type="number" min={0} max={10000000} value={draft.threshold} onChange={set("threshold")} className="df-input max-w-[10rem]" />
        </Field>
      </div>
    </div>
  );
}

/** Lien d'une photo, avec son aperçu dès que le lien semble complet. */
function ImageUrlField({ id, value, onChange }: { id: string; value: string; onChange: (v: string) => void }) {
  const looksComplete = /^https?:\/\/[^\s/]+\.[^\s/]+\S*$/.test(value.trim());
  return (
    <Field label="Photo du produit" id={id} hint="Collez le lien d'une photo en ligne (facultatif).">
      <div className="flex items-center gap-3">
        <input
          id={id}
          type="url"
          maxLength={2000}
          pattern="https?://\S+"
          title="Le lien doit commencer par https://"
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder="https://…/hoodie-boxy.jpg"
          className="df-input"
        />
        {looksComplete && <ProductImage url={value.trim()} />}
      </div>
    </Field>
  );
}

export function PublishProductDialog({ user, onClose, onCreated }: { user: CurrentUser; onClose: () => void; onCreated: (p: Product) => void }) {
  const admin = can.isAdmin(user.roles);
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
    <Modal title="Ajouter un produit" subtitle="Décrivez le produit, puis ses tailles, couleurs et quantités." submitLabel={publish ? "Mettre en vente" : "Enregistrer le brouillon"} busy={busy} error={error} wide onClose={onClose} onSubmit={submit}>
      <Field label="Nom du produit" id="p-name">
        <input id="p-name" required autoFocus maxLength={200} value={name} onChange={(e) => setName(e.target.value)} placeholder="Hoodie en coton épais" className="df-input" />
      </Field>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <Field label="Marque" id="p-brand">
          <input id="p-brand" maxLength={100} value={brand} onChange={(e) => setBrand(e.target.value)} placeholder="Atelier Sud" className="df-input" />
        </Field>
        <Field label="Catégorie" id="p-category">
          <input id="p-category" maxLength={100} value={category} onChange={(e) => setCategory(e.target.value)} placeholder="Vêtements" className="df-input" />
        </Field>
      </div>
      <Field label="Description" id="p-description">
        <textarea id="p-description" maxLength={4000} rows={3} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Matière, coupe, entretien : ce que le vendeur doit savoir." className="df-input" />
      </Field>
      <ImageUrlField id="p-image" value={imageUrl} onChange={setImageUrl} />
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <Field label="Devise" id="p-currency">
          <select id="p-currency" value={currency} onChange={(e) => setCurrency(e.target.value)} className="df-input df-select">
            {CURRENCIES.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </Field>
        {admin && <OwnerField kind="supplier" id="p-supplier" value={supplierId} onChange={setSupplierId} />}
      </div>

      <div className="flex flex-col gap-4">
        <div className="flex items-center justify-between">
          <span className="df-h-s">Tailles, couleurs et stock</span>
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

      <label className="df-check">
        <input type="checkbox" checked={publish} onChange={(e) => setPublish(e.target.checked)} />
        Mettre en vente tout de suite (sinon le produit reste un brouillon, visible par vous seul)
      </label>
    </Modal>
  );
}

export function AddVariantDialog({ product, onClose, onDone }: { product: Product; onClose: () => void; onDone: (p: Product) => void }) {
  const [draft, setDraft] = useState<VariantDraft>(emptyDraft());
  const { busy, error, submit } = useSubmit(() => products.addVariant(product.id, draftToInput(draft)), onDone);
  return (
    <Modal subtitle={product.name} title="Ajouter une variante" submitLabel="Ajouter" busy={busy} error={error} wide onClose={onClose} onSubmit={submit}>
      <VariantFields idPrefix="add" draft={draft} onChange={setDraft} />
    </Modal>
  );
}

export function EditProductDialog({ product, onClose, onDone }: { product: Product; onClose: () => void; onDone: (p: Product) => void }) {
  const [name, setName] = useState(product.name);
  const [description, setDescription] = useState(product.description ?? "");
  const [brand, setBrand] = useState(product.brand ?? "");
  const [imageUrl, setImageUrl] = useState(product.imageUrl ?? "");
  const [category, setCategory] = useState(product.category ?? "");
  const { busy, error, submit } = useSubmit(
    // imageUrl vide : la photo est retirée
    () => products.update(product.id, { name: name.trim(), description, brand, imageUrl: imageUrl.trim(), category }),
    onDone
  );
  return (
    <Modal subtitle={product.name} title="Modifier le produit" submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <Field label="Nom" id="e-name">
        <input id="e-name" required autoFocus maxLength={200} value={name} onChange={(e) => setName(e.target.value)} className="df-input" />
      </Field>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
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

export function EditVariantDialog({ product, variant, onClose, onDone }: { product: Product; variant: Variant; onClose: () => void; onDone: (p: Product) => void }) {
  const [price, setPrice] = useState(String(variant.wholesalePrice));
  const [threshold, setThreshold] = useState(String(variant.lowStockThreshold ?? 0));
  const [active, setActive] = useState(variant.active);
  const { busy, error, submit } = useSubmit(
    () => products.updateVariant(product.id, variant.sku, { wholesalePrice: num(price), lowStockThreshold: num(threshold), active }),
    onDone
  );
  return (
    <Modal subtitle={`${product.name}, ${variantLabel(variant)}`} title="Modifier la variante" submitLabel="Enregistrer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <Field label={`Prix de gros (${product.currency})`} id="ev-price">
          <input id="ev-price" required autoFocus type="number" min={0} step="0.001" value={price} onChange={(e) => setPrice(e.target.value)} className="df-input" />
        </Field>
        <Field label="Alerte de stock faible" id="ev-threshold">
          <input id="ev-threshold" type="number" min={0} max={10000000} value={threshold} onChange={(e) => setThreshold(e.target.value)} className="df-input" />
        </Field>
      </div>
      <label className="df-check">
        <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
        En vente (décochez pour retirer cette variante)
      </label>
    </Modal>
  );
}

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
      subtitle={`${product.name}, ${variantLabel(variant)}`}
      title={mode === "restock" ? "Réapprovisionner" : "Corriger le stock"}
      submitLabel={mode === "restock" ? "Ajouter au stock" : "Enregistrer le stock"}
      busy={busy}
      error={error}
      onClose={onClose}
      onSubmit={submit}
    >
      <p className="df-p">
        En stock : <b>{variant.physicalStock ?? "—"}</b>, dont <b>{variant.reservedStock ?? 0}</b> déjà réservés par des vendeurs.
      </p>
      <Field
        label={mode === "restock" ? "Quantité à ajouter" : "Quantité réelle en stock"}
        id="s-qty"
        hint={mode === "set" ? "Comptez aussi les articles déjà réservés." : undefined}
      >
        <input id="s-qty" required autoFocus type="number" min={mode === "restock" ? 1 : 0} max={10000000} value={quantity} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setQuantity(e.target.value)} className="df-input" />
      </Field>
      {mode === "restock" && (
        <Field label="Numéro du bon de livraison (facultatif)" id="s-ref" hint="Un même bon ne peut pas être ajouté deux fois.">
          <input id="s-ref" maxLength={100} value={reference} onChange={(e) => setReference(e.target.value)} placeholder="BL-2026-0412" className="df-input" />
        </Field>
      )}
    </Modal>
  );
}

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
    <Modal subtitle={`${product.name}, ${variantLabel(variant)}`} title="Réserver du stock" submitLabel="Réserver" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <p className="df-p">
        <b>{variant.availableStock ?? 0}</b> disponibles. Les articles réservés vous sont gardés ; passé le délai, ils retournent en vente.
      </p>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <Field label="Quantité" id="r-qty">
          <input id="r-qty" required autoFocus type="number" min={1} max={1000000} value={qty} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setQty(e.target.value)} className="df-input" />
        </Field>
        <Field label="Durée (heures)" id="r-hours" hint="48 heures par défaut.">
          <input id="r-hours" type="number" min={1} max={8760} value={hours} onFocus={(e) => e.currentTarget.select()} onChange={(e) => setHours(e.target.value)} className="df-input" />
        </Field>
      </div>
      {admin && <OwnerField kind="seller" id="r-merchant" value={merchantId} onChange={setMerchantId} />}
    </Modal>
  );
}
