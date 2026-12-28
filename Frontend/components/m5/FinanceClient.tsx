"use client";

import { MERCHANT_ROLES, STAFF_ROLES, SUPPLIER_ROLES } from "@/lib/m5";
import OwnerFinance from "./OwnerFinance";
import StaffFinance from "./StaffFinance";

export default function FinanceClient({
  roles,
  merchantId,
  supplierId,
}: {
  roles: string[];
  merchantId?: string;
  supplierId?: string;
}) {
  const has = (allowed: string[]) => roles.some((role) => allowed.includes(role));

  return (
    <div className="space-y-6">
      <section className="rounded-2xl border border-slate-700 bg-slate-800/80 p-6">
        <p className="text-xs font-semibold uppercase tracking-[0.16em] text-teal-300">M5 · Transaction Service</p>
        <h1 className="mt-2 text-2xl font-bold text-white">Finances</h1>
        <p className="mt-2 max-w-2xl text-sm text-slate-300">
          Chaque commande livrée est répartie entre le fournisseur, la plateforme et le marchand.
        </p>
      </section>

      {has(STAFF_ROLES) && <StaffFinance />}
      {has(MERCHANT_ROLES) && merchantId && <OwnerFinance kind="merchant" ownerId={merchantId} />}
      {has(SUPPLIER_ROLES) && supplierId && <OwnerFinance kind="supplier" ownerId={supplierId} />}
    </div>
  );
}
