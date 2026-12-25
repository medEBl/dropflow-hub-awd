/**
 * À n'importer que depuis du code serveur (pages et routes), jamais depuis un composant client.
 * Nom de l'utilisateur dans le jeton Keycloak (preferred_username) : c'est le nom que M3 enregistre comme agent
 * (assignedAgentId, historique). Simple lecture du jeton déjà validé par Auth.js ; M3 le revérifie à chaque appel.
 */
export function usernameFromToken(token: string | undefined): string | undefined {
  try {
    const payload = token?.split(".")[1];
    if (!payload) return undefined;
    return JSON.parse(Buffer.from(payload, "base64").toString("utf-8")).preferred_username;
  } catch {
    return undefined;
  }
}
