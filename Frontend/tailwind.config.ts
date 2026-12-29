import type { Config } from "tailwindcss";

/** Tailwind sert à placer les éléments ; couleurs et composants sont dans app/theme.css. */
const config: Config = {
  content: ["./app/**/*.{ts,tsx}", "./components/**/*.{ts,tsx}"],
  plugins: [],
};

export default config;
