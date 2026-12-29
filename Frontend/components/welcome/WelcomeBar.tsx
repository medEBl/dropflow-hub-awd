"use client";

import Link from "next/link";
import { Moon, Sun } from "lucide-react";
import { useTheme } from "@/components/shell/theme";
import { Logo } from "@/components/ui/Logo";

/** Barre des pages publiques : logo, liens de la page, thème, puis les boutons de compte. */
export default function WelcomeBar({ children }: { children?: React.ReactNode }) {
  const [theme, setTheme] = useTheme();
  return (
    <header className="df-wbar">
      <Link href="/" aria-label="DropFlow, accueil" className="df-logo">
        <Logo />
      </Link>
      <div className="df-wbar__end">
        <button type="button" className="df-iconbtn" onClick={() => setTheme(theme === "dark" ? "light" : "dark")} aria-label={theme === "dark" ? "Passer en mode clair" : "Passer en mode sombre"}>
          {theme === "dark" ? <Sun /> : <Moon />}
        </button>
        {children}
      </div>
    </header>
  );
}
