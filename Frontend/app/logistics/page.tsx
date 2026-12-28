import { auth } from "@/auth";
import LogisticsClient from "@/components/m4/LogisticsClient";

export const metadata = { title: "Logistique | DropFlow Hub" };

const AUTH_DISABLED = process.env.AUTH_DISABLED === "true";

export default async function LogisticsPage() {
  const roles = AUTH_DISABLED ? ["ADMIN"] : ((await auth())?.roles ?? []);
  return <LogisticsClient roles={roles} />;
}
