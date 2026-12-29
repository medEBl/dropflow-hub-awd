/** Nombre à la française : 1 700,50. L'espace fine de fr-FR est invisible avec la police du site, d'où l'espace normale insécable. */
export const number = (value: number, options?: Intl.NumberFormatOptions) => value.toLocaleString("fr-FR", options).replace(/\u202f/g, "\u00a0");

/** Date envoyée par un service. Le service finance n'indique pas le fuseau : ses heures sont en temps universel. */
export const toDate = (iso: string) => new Date(/T.*(Z|[+-]\d\d:?\d\d)$/.test(iso) || !iso.includes("T") ? iso : `${iso}Z`);
