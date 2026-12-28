import { auth } from "@/auth";
import FinanceClient from "@/components/m5/FinanceClient";

export const metadata = { title: "Finances | DropFlow Hub" };

export default async function FinancePage() {
  const session = await auth();
  return (
    <FinanceClient
      roles={session?.roles ?? []}
      merchantId={session?.user?.merchantId || session?.user?.id}
      supplierId={session?.user?.supplierId || session?.user?.id}
    />
  );
}
