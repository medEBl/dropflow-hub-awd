"use client";

import { useEffect, useState } from "react";
import { THEME_KEY } from "./themeScript";

export type Theme = "dark" | "light";
export function useTheme(): [Theme, (theme: Theme) => void] {
  const [theme, setTheme] = useState<Theme>("dark");
  useEffect(() => {
    const read = () => setTheme(document.documentElement.dataset.theme === "light" ? "light" : "dark");
    read();
    window.addEventListener("df-theme", read);
    return () => window.removeEventListener("df-theme", read);
  }, []);
  return [
    theme,
    (next) => {
      document.documentElement.dataset.theme = next;
      try {
        localStorage.setItem(THEME_KEY, next);
        // La page de connexion n'est pas servie par ce site : elle lit le choix dans ce cookie
        document.cookie = `${THEME_KEY}=${next}; path=/; max-age=31536000; samesite=lax`;
      } catch {
        /* stockage refusé : le choix vaut pour cette page seulement */
      }
      window.dispatchEvent(new Event("df-theme"));
    },
  ];
}
