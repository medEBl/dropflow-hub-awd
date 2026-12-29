"use client";

import Link from "next/link";
import { ArrowRight, Check, PackageSearch, PhoneCall, Store, Wallet, Warehouse } from "lucide-react";
import { Logo } from "@/components/ui/Logo";
import { PointerGlow, useEnter } from "@/components/ui/motion";
import ProfitCalculator from "@/components/ui/ProfitCalculator";
import FlowLines from "./FlowLines";
import OrderStory from "./OrderStory";
import WelcomeBar from "./WelcomeBar";

const STEPS = [
  { icon: PackageSearch, title: "Choisissez un produit", text: "Les fournisseurs affichent leur prix et leur stock réel. Vous n'achetez rien à l'avance." },
  { icon: Store, title: "Vendez à votre prix", text: "Reliez votre boutique Shopify ou WooCommerce, ou saisissez la commande vous-même." },
  { icon: PhoneCall, title: "Nous confirmons et livrons", text: "Un agent appelle chaque client. Le colis part seulement quand la réponse est oui." },
  { icon: Wallet, title: "Vous encaissez", text: "Le client paie à la livraison. Votre bénéfice arrive dans votre portefeuille." },
];

const AUDIENCES = [
  {
    id: "vendeurs",
    icon: Store,
    title: "Vous vendez",
    text: "Occupez-vous de votre publicité. Le reste est pris en charge.",
    points: ["Des produits prêts à vendre, avec photos et stock à jour", "Vos commandes suivies de l'appel jusqu'à la livraison", "Des conseillers qui répondent sur vos publicités", "Un virement demandé en deux clics"],
    href: "/register?type=vendeur",
    action: "Ouvrir un compte vendeur",
  },
  {
    id: "fournisseurs",
    icon: Warehouse,
    title: "Vous fournissez",
    text: "Vos produits vendus par plusieurs boutiques, sans vous occuper des clients.",
    points: ["Un seul stock, partagé entre tous les vendeurs", "Une alerte avant la rupture", "Des colis collectés, emballés et livrés pour vous", "Votre part versée à chaque livraison"],
    href: "/register?type=fournisseur",
    action: "Ouvrir un compte fournisseur",
  },
];

const QUESTIONS = [
  ["Dois-je acheter du stock ?", "Non. Le produit reste chez le fournisseur jusqu'à ce que votre client confirme sa commande."],
  ["Combien ça coûte ?", "Il n'y a pas d'abonnement. DropFlow prend une commission seulement sur les commandes livrées."],
  ["Quand suis-je payé ?", "Dès que le client reçoit et paie son colis, votre bénéfice s'ajoute à votre solde. Vous demandez ensuite un virement sur votre compte bancaire."],
  ["Et si le client veut échanger l'article ?", "Vous créez la demande en ligne. L'article revient, il est contrôlé, puis le remplacement est envoyé."],
];

/** Page d'accueil publique. */
export default function Landing() {
  const root = useEnter<HTMLDivElement>();
  return (
    <div ref={root} className="df-land">
      <PointerGlow />
      <WelcomeBar>
        <Link href="/login" className="df-btn is--ghost" prefetch={false}>
          Se connecter
        </Link>
        <Link href="/register" className="df-btn is--primary !hidden sm:!inline-flex">
          Créer un compte
        </Link>
      </WelcomeBar>

      <main>
        <section className="df-hero">
          <FlowLines />
          <div className="df-hero__text">
            <h1 className="df-hero__title" data-reveal>
              Vendez en ligne. <span className="df-grad">On s&apos;occupe du reste.</span>
            </h1>
            <p className="df-hero__lead" data-reveal>
              Choisissez un produit et fixez votre prix. DropFlow appelle le client, livre le colis et vous verse votre bénéfice.
            </p>
            <div className="flex flex-wrap gap-3" data-reveal>
              <Link href="/register" className="df-btn is--primary is--big">
                Créer un compte <ArrowRight className="df-btn__icon" />
              </Link>
              <a href="#fonctionnement" className="df-btn is--big">
                Comment ça marche
              </a>
            </div>
            <p className="df-small" data-reveal>
              Sans abonnement. Une commission seulement sur les commandes livrées.
            </p>
          </div>
          <OrderStory />
        </section>

        <section id="fonctionnement" className="df-land__section">
          <h2 className="df-land__title" data-reveal>
            Du produit au paiement, en quatre étapes
          </h2>
          <ol className="df-path">
            {STEPS.map(({ icon: Icon, title, text }) => (
              <li key={title} data-reveal>
                <span className="df-path__node">
                  <Icon />
                </span>
                <h3 className="df-h-s">{title}</h3>
                <p className="df-p">{text}</p>
              </li>
            ))}
          </ol>
        </section>

        <section className="df-land__section df-land__split">
          <div className="flex flex-col gap-4" data-reveal>
            <h2 className="df-land__title">Combien <span className="whitespace-nowrap">pouvez-vous</span> gagner ?</h2>
            <p className="df-hero__lead">Bougez les curseurs : votre bénéfice est la différence entre votre prix et celui du fournisseur.</p>
          </div>
          <ProfitCalculator />
        </section>

        <section className="df-land__section grid lg:grid-cols-2 gap-6">
          {AUDIENCES.map(({ id, icon: Icon, title, text, points, href, action }) => (
            <article key={id} id={id} data-reveal className="df-card is--glow p-8 flex flex-col gap-6">
              <span className="df-pageicon">
                <Icon />
              </span>
              <div className="flex flex-col gap-2">
                <h2 className="df-h-l">{title}</h2>
                <p className="df-p">{text}</p>
              </div>
              <ul className="flex flex-col gap-3 flex-1">
                {points.map((point) => (
                  <li key={point} className="flex gap-3">
                    <Check className="w-5 h-5 shrink-0 mt-0.5" style={{ color: "var(--df-aqua)" }} /> {point}
                  </li>
                ))}
              </ul>
              <Link href={href} className="df-btn self-start">
                {action} <ArrowRight className="df-btn__icon" />
              </Link>
            </article>
          ))}
        </section>

        <section className="df-land__section df-land__split">
          <h2 className="df-land__title" data-reveal>
            Questions fréquentes
          </h2>
          <div className="flex flex-col gap-3" data-reveal>
            {QUESTIONS.map(([question, answer]) => (
              <details key={question} className="df-faq">
                <summary>{question}</summary>
                <p className="df-p">{answer}</p>
              </details>
            ))}
          </div>
        </section>

        <section className="df-land__section">
          <div className="df-land__end" data-reveal>
            <h2 className="df-land__title">Votre première vente commence ici</h2>
            <Link href="/register" className="df-btn is--big !bg-white !text-[#7c1d2c] !border-white">
              Créer un compte <ArrowRight className="df-btn__icon" />
            </Link>
          </div>
        </section>
      </main>

      <footer className="df-land__foot">
        <Logo />
        <span className="df-small">© {new Date().getFullYear()} DropFlow</span>
        <Link href="/login" className="df-small hover:underline" prefetch={false}>
          Se connecter
        </Link>
      </footer>
    </div>
  );
}
