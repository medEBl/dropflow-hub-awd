import { Activity, LayoutDashboard, MessageCircle, Package, PhoneCall, Repeat2, Settings, ShoppingBag, Store, Truck, Users, Wallet, type LucideIcon } from "lucide-react";
import { PRODUCT_ROLES } from "@/lib/m1";
import { INTEGRATION_ROLES } from "@/lib/m2";
import { CALL_CENTER_ROLES, ORDER_ROLES } from "@/lib/m3";
import { LOGISTICS_ROLES } from "@/lib/m4";
import { FINANCE_ROLES } from "@/lib/m5";
import { EXCHANGE_ROLES } from "@/lib/m6";
import { hasRole } from "@/lib/roles";

/** Ce qui attend l'utilisateur, affiché dans le menu et dans la cloche. */
export type TaskKey = "calls" | "parcels" | "exchanges" | "payouts" | "tickets" | "stock";

export interface NavItem {
  href: string;
  label: string;
  icon: LucideIcon;
  task?: TaskKey;
}

/** Menu d'un utilisateur : seulement les pages que son compte peut ouvrir. */
export function navFor(roles: string[]): { title: string | null; items: NavItem[] }[] {
  const allowed = (wanted: string[]) => roles.some((role) => wanted.includes(role));
  const products = hasRole(roles, "ADMIN") ? "Produits" : hasRole(roles, "SUPPLIER") ? "Mes produits" : "Marketplace";
  const shops = hasRole(roles, "MERCHANT") ? "Mes boutiques" : "Boutiques";
  const support = hasRole(roles, "MERCHANT", "SUPPORT", "ADMIN");
  const show = (ok: boolean, item: NavItem) => (ok ? [item] : []);
  return [
    { title: null, items: [{ href: "/dashboard", label: "Tableau de bord", icon: LayoutDashboard }] },
    {
      title: "Vendre",
      items: [
        ...show(allowed(PRODUCT_ROLES), { href: "/products", label: products, icon: Package, task: "stock" }),
        ...show(allowed(INTEGRATION_ROLES), { href: "/integrations", label: shops, icon: Store }),
        ...show(allowed(ORDER_ROLES), { href: "/orders", label: "Commandes", icon: ShoppingBag }),
        ...show(allowed(CALL_CENTER_ROLES), { href: "/call-center", label: "Confirmation", icon: PhoneCall, task: "calls" }),
      ],
    },
    {
      title: "Livrer et encaisser",
      items: [
        ...show(allowed(LOGISTICS_ROLES), { href: "/logistics", label: "Livraisons", icon: Truck, task: "parcels" }),
        ...show(allowed(EXCHANGE_ROLES), { href: "/exchanges", label: "Échanges", icon: Repeat2, task: "exchanges" }),
        ...show(allowed(FINANCE_ROLES), { href: "/finance", label: "Finances", icon: Wallet, task: "payouts" }),
      ],
    },
    {
      title: "Compte",
      items: [
        ...show(support, { href: "/support", label: hasRole(roles, "SUPPORT") ? "Demandes" : "Conseil", icon: MessageCircle, task: "tickets" }),
        ...show(hasRole(roles, "ADMIN"), { href: "/events", label: "Activité", icon: Activity }),
        ...show(hasRole(roles, "ADMIN"), { href: "/admin", label: "Utilisateurs", icon: Users }),
        { href: "/settings", label: "Paramètres", icon: Settings },
      ],
    },
  ].filter((group) => group.items.length > 0);
}

/** Fil d'Ariane : la page du menu, puis l'élément ouvert. */
export function crumbs(pathname: string, items: NavItem[]): { parent?: NavItem; current: string } {
  const item = items.find(({ href }) => pathname === href || pathname.startsWith(`${href}/`));
  if (!item) return { current: "DropFlow" };
  if (pathname === item.href) return { current: item.label };
  const last = decodeURIComponent(pathname.split("/").pop() ?? "");
  const detail = pathname.startsWith("/integrations/logs")
    ? "Historique"
    : pathname.startsWith("/integrations/")
      ? "Boutique"
      : pathname.startsWith("/products/")
        ? "Fiche produit"
        : pathname.startsWith("/support/")
          ? "Conversation"
          : `N° ${last}`;
  return { parent: item, current: detail };
}
