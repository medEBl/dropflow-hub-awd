"use client";

import { createContext, useEffect, useRef, useState } from "react";
import { products, productStockLevel } from "@/lib/m1";
import { can as canOrders, orders } from "@/lib/m3";
import { can as canParcels, logistics } from "@/lib/m4";
import { m5, STAFF_ROLES } from "@/lib/m5";
import { can as canExchanges, exchanges } from "@/lib/m6";
import { tickets } from "@/lib/m7";
import { hasRole, type CurrentUser } from "@/lib/roles";
import type { TaskKey } from "./nav";

export interface Task {
  key: TaskKey;
  count: number;
  label: string;
  href: string;
}

/** Les mêmes compteurs pour les pages, sans les demander deux fois. null : premier chargement en cours. */
export const TasksContext = createContext<Task[] | null>(null);

const EVERY_MS = 30_000;
const s = (n: number) => (n > 1 ? "s" : "");

/** Un compteur par sujet, selon ce que l'utilisateur a le droit de traiter. */
function sources({ roles, supplierId }: CurrentUser): (() => Promise<Task>)[] {
  const list: (() => Promise<Task>)[] = [];
  if (canOrders.call(roles))
    list.push(async () => {
      const [first, again] = await Promise.all([orders.list("PENDING_CALL"), orders.list("TO_CALL_BACK")]);
      const count = first.length + again.length;
      return { key: "calls", count, label: `${count} commande${s(count)} à confirmer`, href: "/call-center" };
    });
  if (canParcels.act(roles))
    list.push(async () => {
      const count = (await logistics.parcels()).filter((p) => ["TO_COLLECT", "COLLECTED", "PACKED"].includes(p.status)).length;
      return { key: "parcels", count, label: `${count} colis à préparer`, href: "/logistics" };
    });
  if (canExchanges.decide(roles))
    list.push(async () => {
      const count = (await exchanges.list("INSPECTED")).length;
      return { key: "exchanges", count, label: `${count} échange${s(count)} à valider`, href: "/exchanges" };
    });
  else if (canExchanges.inspect(roles))
    list.push(async () => {
      const count = (await exchanges.list("PENDING_VERIFICATION")).length;
      return { key: "exchanges", count, label: `${count} retour${s(count)} à contrôler`, href: "/exchanges" };
    });
  if (roles.some((role) => STAFF_ROLES.includes(role)))
    list.push(async () => {
      const count = (await m5.payouts("REQUESTED")).length;
      return { key: "payouts", count, label: `${count} virement${s(count)} à valider`, href: "/finance" };
    });
  if (hasRole(roles, "SUPPORT", "ADMIN", "MERCHANT")) {
    const staff = hasRole(roles, "SUPPORT", "ADMIN");
    list.push(async () => {
      const count = (await tickets.list()).filter((t) => t.status === (staff ? "OPEN" : "ANSWERED")).length;
      return { key: "tickets", count, label: staff ? `${count} demande${s(count)} sans réponse` : `${count} réponse${s(count)} d'un conseiller`, href: "/support" };
    });
  }
  if (hasRole(roles, "SUPPLIER"))
    list.push(async () => {
      const page = await products.list({ supplierId, status: "ACTIVE", size: 100 });
      const count = page.content.filter((p) => ["low", "out"].includes(productStockLevel(p))).length;
      return { key: "stock", count, label: `${count} produit${s(count)} à réapprovisionner`, href: "/products" };
    });
  return list;
}

/**
 * Compteurs du menu et de la cloche, mis à jour tout seuls. `news` : ce qui vient d'arriver depuis la dernière mise à jour.
 * Un service indisponible est ignoré : son compteur garde sa dernière valeur.
 */
export function useTasks(user: CurrentUser) {
  const [tasks, setTasks] = useState<Task[] | null>(null);
  const [balance, setBalance] = useState<number | null>(null);
  const [news, setNews] = useState<Task | null>(null);
  const known = useRef(new Map<TaskKey, Task>());
  /** Relit les compteurs tout de suite, sans annoncer une seconde fois ce qu'une notification vient de dire. */
  const refresh = useRef<() => void>(() => {});

  useEffect(() => {
    let stopped = false;
    const load = async (silent = false) => {
      if (document.hidden) return;
      const results = await Promise.allSettled(sources(user).map((source) => source()));
      if (stopped) return;
      for (const result of results) {
        if (result.status !== "fulfilled") continue;
        const before = known.current.get(result.value.key);
        if (!silent && before && result.value.count > before.count) setNews(result.value);
        known.current.set(result.value.key, result.value);
      }
      setTasks(Array.from(known.current.values()));

      const owner = hasRole(user.roles, "MERCHANT") ? user.merchantId : hasRole(user.roles, "SUPPLIER") ? user.supplierId : null;
      if (owner) {
        const wallet = await m5.wallet(owner).catch(() => undefined);
        if (!stopped && wallet !== undefined) setBalance(wallet?.availableBalance ?? 0);
      }
    };
    load();
    refresh.current = () => load(true);
    const tick = () => load();
    const timer = setInterval(tick, EVERY_MS);
    document.addEventListener("visibilitychange", tick);
    return () => {
      stopped = true;
      clearInterval(timer);
      document.removeEventListener("visibilitychange", tick);
    };
  }, [user]);

  return { tasks, balance, news, clearNews: () => setNews(null), refresh: () => refresh.current() };
}
