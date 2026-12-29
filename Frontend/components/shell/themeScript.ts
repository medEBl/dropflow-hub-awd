export const THEME_KEY = "df-theme";

/** Exécuté avant l'affichage de la page (app/layout.tsx) : pas de flash de l'autre thème. */
export const THEME_SCRIPT = `try{document.documentElement.dataset.theme=localStorage.getItem("${THEME_KEY}")==="light"?"light":"dark"}catch(e){}`;
