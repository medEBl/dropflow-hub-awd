import { auth } from "@/auth";
import ParcelDetail from "@/components/m4/ParcelDetail";

export const metadata = { title: "Colis | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function ParcelPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((await auth())?.roles ?? []);
  return <ParcelDetail id={id} roles={roles} />;
}
