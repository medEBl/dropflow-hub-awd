"use client";

import { Wallet } from "lucide-react";
import { PageHeader } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { MERCHANT_ROLES, STAFF_ROLES, SUPPLIER_ROLES } from "@/lib/m5";
import { hasRole, type CurrentUser } from "@/lib/roles";
import OwnerFinance from "./OwnerFinance";
import StaffFinance from "./StaffFinance";

/** L'argent, selon le compte : portefeuille du vendeur ou du fournisseur, vue d'ensemble pour l'équipe. */
export default function FinanceClient({ user }: { user: CurrentUser }) {
  const staff = hasRole(user.roles, ...STAFF_ROLES);
  const root = useEnter<HTMLDivElement>();
  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        icon={Wallet}
        title={staff ? "Finances" : "Mon portefeuille"}
        description={staff ? "Chaque commande livrée est partagée entre le fournisseur, la plateforme et le vendeur." : "Vos gains arrivent automatiquement dès qu'une commande est livrée."}
      />
      {staff && <StaffFinance />}
      {hasRole(user.roles, ...MERCHANT_ROLES) && <OwnerFinance kind="merchant" ownerId={user.merchantId} name={user.name} />}
      {hasRole(user.roles, ...SUPPLIER_ROLES) && <OwnerFinance kind="supplier" ownerId={user.supplierId} name={user.name} />}
    </div>
  );
}
