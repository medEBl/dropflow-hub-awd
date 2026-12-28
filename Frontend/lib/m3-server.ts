/**
 * À n'importer que depuis du code serveur (pages et routes), jamais depuis un composant client.
 * Nom de l'utilisateur dans le jeton Keycloak (preferred_username) : c'est le nom que M3 enregistre comme agent
 * (assignedAgentId, historique). Simple lecture du jeton déjà validé par Auth.js ; M3 le revérifie à chaque appel.
 */
export function usernameFromToken(token: string | undefined): string | undefined {
  return claims(token)?.preferred_username;
}

/** Marchand du jeton, même règle que M3 (CurrentUser.merchantScope) : claim merchant_id, sinon sub. */
export function merchantIdFromToken(token: string | undefined): string | undefined {
  const c = claims(token);
  return c?.merchant_id || c?.sub;
}

function claims(token: string | undefined): Record<string, string> | undefined {
  try {
    const payload = token?.split(".")[1];
    return payload ? JSON.parse(Buffer.from(payload, "base64").toString("utf-8")) : undefined;
  } catch {
    return undefined;
  }
}
