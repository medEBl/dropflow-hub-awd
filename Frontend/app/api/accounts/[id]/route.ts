import { AccountError, setAccountActive } from "@/lib/server/accounts";
import { answerFor } from "@/lib/server/reply";

/** Suspend ou réactive un compte. */
export const PATCH = (request: Request, { params }: { params: Promise<{ id: string }> }) =>
  answerFor(request, ["ADMIN"], async (me) => {
    const { id } = await params;
    const { active } = await request.json().catch(() => ({}));
    if (typeof active !== "boolean") throw new AccountError(400, "Cette action n'est pas valide.");
    if (id === me) throw new AccountError(400, "Vous ne pouvez pas suspendre votre propre compte.");
    await setAccountActive(id, active);
    return { active };
  });
