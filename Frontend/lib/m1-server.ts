/**
 * À n'importer que depuis du code serveur (pages et routes), jamais depuis un composant client.
 * Identifiant (`sub`) du jeton Keycloak : sert à filtrer « mes produits » côté fournisseur.
 * Simple lecture du jeton déjà validé par Auth.js (la vérification de fond reste faite par M1 à chaque appel).
 */
export function subFromToken(token: string | undefined): string | undefined {
  try {
    const payload = token?.split(".")[1];
    if (!payload) return undefined;
    return JSON.parse(Buffer.from(payload, "base64").toString("utf-8")).sub;
  } catch {
    return undefined;
  }
}
