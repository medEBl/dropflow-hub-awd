import Link from "next/link";
import { Compass } from "lucide-react";
import AuthFrame from "@/components/welcome/AuthFrame";

export const metadata = { title: "Page introuvable" };

export default function NotFound() {
  return (
    <AuthFrame>
      <span className="df-pageicon">
        <Compass />
      </span>
      <div className="flex flex-col gap-2">
        <h1 className="df-h-l">Cette page n&apos;existe pas</h1>
        <p className="df-p">Le lien est peut-être ancien ou mal recopié.</p>
      </div>
      <Link href="/dashboard" className="df-btn is--primary is--block">
        Aller à mon espace
      </Link>
    </AuthFrame>
  );
}
