"use client";

import Link from "next/link";
import { ArrowRight, Check, LogIn } from "lucide-react";
import { Logo } from "@/components/ui/Logo";
import { PointerGlow, useEnter } from "@/components/ui/motion";
import ProfitCalculator from "@/components/ui/ProfitCalculator";
import Film from "./film/Film";
import Parcel from "./film/Parcel";
import { QUESTIONS } from "./film/content";
import WelcomeBar from "./WelcomeBar";

const AUDIENCES = [
  {
    id: "vendeurs",
    title: "Vous vendez",
    text: "Occupez-vous de votre publicité. Le reste est pris en charge.",
    points: ["Des produits prêts à vendre, avec photos et stock à jour", "Vos commandes suivies de l'appel jusqu'à la livraison", "Des conseillers qui répondent sur vos publicités", "Un virement demandé en deux clics"],
    href: "/register?type=vendeur",
    action: "Ouvrir un compte vendeur",
  },
  {
    id: "fournisseurs",
    title: "Vous fournissez",
    text: "Vos produits vendus par plusieurs boutiques, sans vous occuper des clients.",
    points: ["Un seul stock, partagé entre tous les vendeurs", "Une alerte avant la rupture", "Des colis collectés, emballés et livrés pour vous", "Votre part versée à chaque livraison"],
    href: "/register?type=fournisseur",
    action: "Ouvrir un compte fournisseur",
  },
];

/** Page d'accueil publique : le film d'une commande, puis les informations pratiques. */
export default function Landing() {
  const root = useEnter<HTMLDivElement>();
  return (
    <div ref={root} className="df-land is--film">
      <PointerGlow />
      <WelcomeBar>
        <Link href="/login" className="df-btn is--ghost df-land__login" prefetch={false} aria-label="Se connecter">
          <LogIn className="df-btn__icon" /> <span>Se connecter</span>
        </Link>
        <Link href="/register" className="df-btn is--primary">
          Créer un compte
        </Link>
      </WelcomeBar>

      <main>
        <Film>
          <h1 className="df-film__h1">
            Vendez en ligne. <span>On s&apos;occupe du reste.</span>
          </h1>
          <p className="df-hero__lead">Choisissez un produit et fixez votre prix. DropFlow appelle le client, livre le colis et vous verse votre bénéfice.</p>
          <div className="flex flex-wrap gap-3" data-actions>
            <Link href="/register" className="df-btn is--primary is--big">
              Créer un compte <ArrowRight className="df-btn__icon" />
            </Link>
            <a href="#fonctionnement" className="df-btn is--big">
              Comment ça marche
            </a>
          </div>
          <p className="df-small">Sans abonnement. Une commission seulement sur les commandes livrées.</p>
        </Film>

        <section className="df-land__section df-land__split">
          <div className="flex flex-col gap-4">
            <h2 className="df-land__title">
              Combien <span className="whitespace-nowrap">pouvez-vous</span> gagner ?
            </h2>
            <p className="df-hero__lead">Bougez les curseurs : votre bénéfice est la différence entre votre prix et celui du fournisseur.</p>
          </div>
          <ProfitCalculator />
        </section>

        <section className="df-land__section df-sides">
          {AUDIENCES.map(({ id, title, text, points, href, action }) => (
            <article key={id} id={id} className="df-sides__one">
              <div className="flex flex-col items-start gap-5">
                <h2 className="df-sides__title">{title}</h2>
                <p className="df-hero__lead">{text}</p>
                <Link href={href} className="df-btn">
                  {action} <ArrowRight className="df-btn__icon" />
                </Link>
              </div>
              <ul>
                {points.map((point) => (
                  <li key={point}>
                    <Check aria-hidden /> {point}
                  </li>
                ))}
              </ul>
            </article>
          ))}
        </section>

        <section className="df-land__section df-land__split">
          <h2 className="df-land__title">Questions fréquentes</h2>
          <div className="flex flex-col gap-3">
            {QUESTIONS.map(([question, answer]) => (
              <details key={question} className="df-faq">
                <summary>{question}</summary>
                <p className="df-p">{answer}</p>
              </details>
            ))}
          </div>
        </section>

        <section className="df-land__section df-last">
          <h2 className="df-last__title">Votre première vente commence ici</h2>
          <Link href="/register" className="df-btn is--primary is--big">
            Créer un compte <ArrowRight className="df-btn__icon" />
          </Link>
          <div className="df-last__line" data-reveal>
            <Parcel />
          </div>
        </section>
      </main>

      <footer className="df-land__foot">
        <Logo />
        <nav aria-label="Pied de page" className="df-foot__links">
          <a href="#fonctionnement">Comment ça marche</a>
          <a href="#vendeurs">Vendeurs</a>
          <a href="#fournisseurs">Fournisseurs</a>
          <Link href="/register">Créer un compte</Link>
          <Link href="/login" prefetch={false}>
            Se connecter
          </Link>
        </nav>
        <span className="df-small">© {new Date().getFullYear()} DropFlow</span>
      </footer>
    </div>
  );
}
