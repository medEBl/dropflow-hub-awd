import Link from "next/link";
import { LockKeyhole } from "lucide-react";
import AuthFrame from "@/components/welcome/AuthFrame";

export const metadata = { title: "Accès réservé" };

export default function UnauthorizedPage() {
  return (
    <AuthFrame>
      <span className="df-pageicon">
        <LockKeyhole />
      </span>
      <div className="flex flex-col gap-2">
        <h1 className="df-h-l">Cette page n&apos;est pas pour votre compte</h1>
        <p className="df-p">Si vous en avez besoin pour votre travail, demandez l&apos;accès à un administrateur.</p>
      </div>
      <Link href="/dashboard" className="df-btn is--primary is--block">
        Retour au tableau de bord
      </Link>
      <a href="/api/auth/logout" className="df-btn is--ghost is--block">
        Changer de compte
      </a>
    </AuthFrame>
  );
}
