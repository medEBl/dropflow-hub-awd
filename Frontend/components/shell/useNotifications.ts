"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { notifications, type Notification, type NotificationList } from "@/lib/m7";

const RETRY_MS = 15_000;

/**
 * Notifications du compte : la liste au départ, puis chaque nouvelle dès qu'elle arrive (`onNew`).
 * La connexion est coupée quand l'onglet est caché et reprise, liste comprise, à son retour : rien n'est manqué.
 * Service indisponible : la cloche garde ce qu'elle a et réessaie.
 */
export function useNotifications(onNew: (notification: Notification) => void) {
  const [list, setList] = useState<NotificationList>({ items: [], unread: 0 });
  const arrived = useRef(onNew);
  arrived.current = onNew;

  useEffect(() => {
    let source: EventSource | null = null;
    let retry: ReturnType<typeof setTimeout> | undefined;
    const close = () => {
      clearTimeout(retry);
      source?.close();
      source = null;
    };
    const open = () => {
      close();
      const mine = new EventSource(notifications.streamUrl);
      source = mine;
      // À chaque connexion, on relit la liste : ce qui est arrivé pendant la coupure y est
      mine.addEventListener("ready", () => {
        notifications
          .list()
          .then((latest) => source === mine && setList(latest))
          .catch(() => {});
      });
      mine.addEventListener("notification", (event) => {
        const fresh: Notification = JSON.parse(event.data);
        setList(({ items, unread }) =>
          items.some((n) => n.id === fresh.id) ? { items, unread } : { items: [fresh, ...items].slice(0, 30), unread: unread + 1 }
        );
        arrived.current(fresh);
      });
      // Le navigateur réessaie seul après une coupure, mais abandonne si le serveur a répondu par une erreur
      mine.onerror = () => {
        if (mine.readyState === EventSource.CLOSED && source === mine) retry = setTimeout(open, RETRY_MS);
      };
    };
    const follow = () => (document.hidden ? close() : open());
    follow();
    document.addEventListener("visibilitychange", follow);
    return () => {
      close();
      document.removeEventListener("visibilitychange", follow);
    };
  }, []);

  const read = useCallback((notification: Notification) => {
    if (notification.read) return;
    setList(({ items, unread }) => ({ items: items.map((n) => (n.id === notification.id ? { ...n, read: true } : n)), unread: Math.max(0, unread - 1) }));
    notifications.read(notification.id).catch(() => {});
  }, []);

  const readAll = useCallback(() => {
    setList(({ items }) => ({ items: items.map((n) => ({ ...n, read: true })), unread: 0 }));
    notifications.readAll().catch(() => {});
  }, []);

  return { ...list, read, readAll };
}
