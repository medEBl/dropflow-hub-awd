import type { Metadata } from "next";
import Landing from "@/components/welcome/Landing";
import { DESCRIPTION, QUESTIONS } from "@/components/welcome/film/content";

export const metadata: Metadata = {
  openGraph: { type: "website", locale: "fr_FR", siteName: "DropFlow", title: "DropFlow — Vendez, on s'occupe du reste", description: DESCRIPTION },
};

/** Données structurées : seulement ce qui est écrit sur la page. */
const DATA = {
  "@context": "https://schema.org",
  "@graph": [
    { "@type": "Organization", name: "DropFlow", description: DESCRIPTION },
    { "@type": "FAQPage", inLanguage: "fr", mainEntity: QUESTIONS.map(([name, text]) => ({ "@type": "Question", name, acceptedAnswer: { "@type": "Answer", text } })) },
  ],
};

export default function HomePage() {
  return (
    <>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(DATA) }} />
      <Landing />
    </>
  );
}
