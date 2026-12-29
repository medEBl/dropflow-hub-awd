import type { Metadata, Viewport } from "next";
import localFont from "next/font/local";
import { THEME_SCRIPT } from "@/components/shell/themeScript";
import "./globals.css";
import "./theme.css";

const display = localFont({ src: "./fonts/bricolage-grotesque.woff2", weight: "200 800", variable: "--font-display", display: "swap" });
const body = localFont({ src: "./fonts/manrope.woff2", weight: "200 800", variable: "--font-body", display: "swap" });

export const metadata: Metadata = {
  title: { default: "DropFlow — Vendez, on s'occupe du reste", template: "%s · DropFlow" },
  description: "Produits de fournisseurs, commandes confirmées par téléphone, livraison et encaissement : toute votre activité de vente en ligne au même endroit.",
};

export const viewport: Viewport = { themeColor: "#0b1020" };

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="fr" data-theme="dark" className={`${display.variable} ${body.variable}`} suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: THEME_SCRIPT }} />
      </head>
      <body>{children}</body>
    </html>
  );
}
