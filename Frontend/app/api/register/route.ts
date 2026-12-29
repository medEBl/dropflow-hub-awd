import { NextResponse } from "next/server";
import { PASSWORD_MIN } from "@/lib/accounts";
import { readForm, registerOwner } from "@/lib/server/accounts";
import { answer } from "@/lib/server/reply";

/** Frein simple contre la création de comptes en masse : 20 inscriptions par minute pour tout le site. */
const recent: number[] = [];
function tooMany() {
  const now = Date.now();
  while (recent.length && now - recent[0] > 60_000) recent.shift();
  return recent.push(now) > 20;
}

/** Inscription d'un vendeur ou d'un fournisseur. Les comptes de l'équipe se créent dans « Utilisateurs ». */
export async function POST(request: Request) {
  if (tooMany()) return NextResponse.json({ status: 429 }, { status: 429 });
  return answer(async () => {
    const form = readForm(await request.json().catch(() => null));
    const { email } = await registerOwner({
      role: form.oneOf("role", ["MERCHANT", "SUPPLIER"] as const),
      firstName: form.text("firstName", "prénom"),
      lastName: form.text("lastName", "nom"),
      company: form.text("company", "nom de l'activité"),
      phone: form.phone(),
      email: form.email(),
      password: form.password(PASSWORD_MIN),
    });
    return { email };
  });
}
