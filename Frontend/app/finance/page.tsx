import { auth } from "@/auth";
import FinanceClient from "@/components/m5/FinanceClient";

export const metadata = { title: "Finances | DropFlow Hub" };

export default async function FinancePage() {
  const roles = (await auth())?.roles ?? [];
  return <FinanceClient roles={roles} />;
}
