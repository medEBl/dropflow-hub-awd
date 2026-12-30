/** Adresse du site vue par le navigateur. Derrière un proxy (cloud), la requête reçue porte l'adresse interne : AUTH_URL donne la vraie. */
export const siteUrl = (request: Request) => new URL(process.env.AUTH_URL || request.url).origin;
