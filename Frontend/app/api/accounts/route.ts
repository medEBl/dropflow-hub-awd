import { PASSWORD_MIN, STAFF } from "@/lib/accounts";
import { addStaff, listAccounts, readForm } from "@/lib/server/accounts";
import { answerFor } from "@/lib/server/reply";

export const GET = (request: Request) => answerFor(request, ["ADMIN"], () => listAccounts());

/** Ajoute un membre de l'équipe. */
export const POST = (request: Request) =>
  answerFor(request, ["ADMIN"], async () => {
    const form = readForm(await request.json().catch(() => null));
    return addStaff({
      role: form.oneOf("role", STAFF),
      firstName: form.text("firstName", "prénom"),
      lastName: form.text("lastName", "nom"),
      email: form.email(),
      password: form.password(PASSWORD_MIN),
    });
  });
