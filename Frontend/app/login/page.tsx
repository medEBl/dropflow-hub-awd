import Link from "next/link";
import { WifiOff } from "lucide-react";
import AuthFrame from "@/components/welcome/AuthFrame";
import Connecting from "@/components/welcome/Connecting";

export const metadata = { title: "Connexion" };

export default async function LoginPage({ searchParams }: { searchParams: Promise<{ callbackUrl?: string; error?: string }> }) {
  const { callbackUrl = "/dashboard", error } = await searchParams;
  if (!error) return <Connecting returnTo={callbackUrl} />;
  return (
    <AuthFrame>
      <span className="df-pageicon">
        <WifiOff />
      </span>
      <div className="flex flex-col gap-2">
        <h1 className="df-h-l">La connexion n&apos;a pas abouti</h1>
        <p className="df-p">Le service de connexion ne répond pas pour le moment. Patientez quelques secondes puis réessayez.</p>
      </div>
      <Link href="/login" className="df-btn is--primary is--block" prefetch={false}>
        Réessayer
      </Link>
      <Link href="/" className="df-btn is--ghost is--block">
        Retour à l&apos;accueil
      </Link>
    </AuthFrame>
  );
}
