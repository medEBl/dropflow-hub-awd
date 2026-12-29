/** Textes de la page d'accueil, partagés avec les données structurées (app/page.tsx). */
export const DESCRIPTION = "Produits de fournisseurs, commandes confirmées par téléphone, livraison et encaissement : toute votre activité de vente en ligne au même endroit.";

export const QUESTIONS: [question: string, answer: string][] = [
  ["Dois-je acheter du stock ?", "Non. Le produit reste chez le fournisseur jusqu'à ce que votre client confirme sa commande."],
  ["Combien ça coûte ?", "Il n'y a pas d'abonnement. DropFlow prend une commission seulement sur les commandes livrées."],
  ["Quand suis-je payé ?", "Dès que le client reçoit et paie son colis, votre bénéfice s'ajoute à votre solde. Vous demandez ensuite un virement sur votre compte bancaire."],
  ["Et si le client veut échanger l'article ?", "Vous créez la demande en ligne. L'article revient, il est contrôlé, puis le remplacement est envoyé."],
];

/** Les scènes 2 à 6 (la première est le haut de page). `at` : début d'entrée, fin d'entrée, début de sortie, fin de sortie. */
export type Window4 = [number, number, number, number];
export interface Caption {
  id: string;
  title: string;
  text: string;
  at: Window4;
  /** Décalage de départ, en pixels ; `wipe` dévoile le texte au lieu de le déplacer. */
  from: { x?: number; y?: number; wipe?: boolean };
  /** Moment du film dessiné quand les animations sont réduites. */
  still: number;
}
export const HERO_OUT: Window4 = [-2, -1, 0.08, 0.32];
export const CAPTIONS: Caption[] = [
  { id: "produit", title: "Choisissez un produit", text: "Les fournisseurs affichent leur prix et leur stock réel. Vous n'achetez rien à l'avance.", at: [0.74, 0.9, 1.14, 1.3], from: { y: 48 }, still: 1.08 },
  { id: "prix", title: "Vendez à votre prix", text: "Reliez votre boutique Shopify ou WooCommerce, ou saisissez la commande vous-même.", at: [1.74, 1.9, 2.16, 2.32], from: { x: -64 }, still: 2.05 },
  { id: "appel", title: "Nous confirmons", text: "Un agent appelle chaque client.", at: [2.74, 2.88, 3.04, 3.12], from: {}, still: 3.0 },
  { id: "oui", title: "Oui.", text: "Le colis part seulement quand la réponse est oui.", at: [3.16, 3.2, 3.36, 3.46], from: { wipe: true }, still: 3.3 },
  { id: "route", title: "Et nous livrons", text: "Livraison et paiement à domicile.", at: [3.74, 3.88, 4.28, 4.46], from: { x: 72 }, still: 4.1 },
  { id: "paiement", title: "Vous encaissez", text: "Le client paie à la livraison. Votre bénéfice arrive dans votre portefeuille.", at: [4.76, 4.9, 8, 9], from: { y: -40 }, still: 5.15 },
];

/** État de la commande d'exemple, affiché pendant le film. */
export const STATUS: [from: number, text: string][] = [
  [1.7, "Lampe de bureau, 79 TND"],
  [2.3, "Commande reçue"],
  [2.8, "Appel en cours"],
  [3.17, "Adresse vérifiée, elle confirme"],
  [3.56, "Colis en route"],
  [4.8, "Colis livré"],
  [5.04, "Vous êtes payé"],
];
export const PROFIT = 30.6;
