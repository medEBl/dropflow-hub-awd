"use client";

import { useState } from "react";
import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { useSubmit } from "@/components/ui/hooks";
import { CopyButton, Dialog, Field, Modal, Note } from "@/components/ui/kit";
import { PLATFORM_LABEL, rememberSecret, shops, type Platform, type ShopConnected } from "@/lib/m2";
import { PlatformBadge } from "./ui";

const HINT: Record<Platform, string> = { SHOPIFY: "ma-boutique.myshopify.com", WOOCOMMERCE: "www.ma-boutique.tn" };

/** Relier une boutique : 1) la nommer, 2) copier le lien et la clé dans Shopify ou WooCommerce. */
export default function ConnectDialog({ onClose, onConnected }: { onClose: () => void; onConnected: () => void }) {
  const [platform, setPlatform] = useState<Platform>("SHOPIFY");
  const [name, setName] = useState("");
  const [domain, setDomain] = useState("");
  const [created, setCreated] = useState<ShopConnected | null>(null);
  const { busy, error, submit } = useSubmit(
    () => shops.connect({ name: name.trim(), platform, domain: domain.trim() }),
    (result) => {
      rememberSecret(result.shop.id, result.webhookSecret);
      setCreated(result);
      onConnected();
    }
  );

  if (created) return <Finish created={created} onClose={onClose} />;
  return (
    <Modal title="Relier une boutique" subtitle="Ses commandes arriveront ici toutes seules." submitLabel="Continuer" busy={busy} error={error} onClose={onClose} onSubmit={submit}>
      <div className="grid grid-cols-2 gap-3" role="group" aria-label="Plateforme">
        {(Object.keys(PLATFORM_LABEL) as Platform[]).map((p) => (
          <button key={p} type="button" className="df-choice" aria-pressed={platform === p} onClick={() => setPlatform(p)}>
            <PlatformBadge platform={p} />
          </button>
        ))}
      </div>
      <Field label="Nom de la boutique" id="shop-name">
        <input id="shop-name" required autoFocus maxLength={120} value={name} onChange={(e) => setName(e.target.value)} placeholder="Ma boutique" className="df-input" />
      </Field>
      <Field label="Adresse de la boutique" id="shop-domain" hint={`Par exemple ${HINT[platform]}`}>
        <input id="shop-domain" required value={domain} onChange={(e) => setDomain(e.target.value)} placeholder={HINT[platform]} className="df-input" autoCapitalize="none" spellCheck={false} />
      </Field>
    </Modal>
  );
}

function Finish({ created: { shop, webhookSecret }, onClose }: { created: ShopConnected; onClose: () => void }) {
  const shopify = shop.platform === "SHOPIFY";
  const steps = shopify
    ? ["Dans Shopify, ouvrez Paramètres, puis Notifications, puis Webhooks.", "Créez un webhook « Création de commande » au format JSON avec ce lien :", "Gardez cette clé : elle prouve que les commandes viennent bien de votre boutique."]
    : ["Dans WordPress, ouvrez WooCommerce, puis Réglages, puis Avancé, puis Webhooks.", "Ajoutez un webhook « Commande créée » avec cette URL de livraison :", "Collez cette clé dans le champ « Secret », puis enregistrez :"];
  return (
    <Dialog title={`${shop.name} est presque prête`} subtitle={`Dernière étape, dans ${PLATFORM_LABEL[shop.platform]}.`} onClose={onClose}>
      <ol className="flex flex-col gap-5">
        {steps.map((text, i) => (
          <li key={i} className="grid grid-cols-[2rem_minmax(0,1fr)] gap-3">
            <span className="grid place-items-center w-8 h-8 rounded-full bg-[var(--df-accent-soft)] text-[var(--df-accent-text)] font-bold text-sm">{i + 1}</span>
            <div className="flex flex-col gap-2.5 min-w-0 pt-1">
              <span className="text-[0.9375rem]">{text}</span>
              {i > 0 && (
                <div className="flex items-center gap-2">
                  <code className="df-code">{i === 1 ? shop.webhookUrl : webhookSecret}</code>
                  <CopyButton value={i === 1 ? shop.webhookUrl : webhookSecret} />
                </div>
              )}
            </div>
          </li>
        ))}
      </ol>
      <Note tone="warn">
        <b>Copiez la clé maintenant.</b> Pour votre sécurité, elle ne sera plus affichée après la fermeture de cette fenêtre.
      </Note>
      <div className="flex flex-wrap justify-end gap-2">
        <button type="button" onClick={onClose} className="df-btn is--ghost">
          Terminer
        </button>
        <Link href={`/integrations/shops/${shop.id}`} className="df-btn is--primary">
          Ouvrir la boutique <ArrowRight className="df-btn__icon" />
        </Link>
      </div>
    </Dialog>
  );
}
