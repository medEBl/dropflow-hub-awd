"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { messageOf } from "./kit";

/**
 * Charge des données, puis les rafraîchit toutes les `every` ms tant que la page est affichée.
 * `key` : relance le chargement (et vide l'écran) quand il change. Une réponse en retard sur un ancien `key` est ignorée.
 */
export function useLoad<T>(load: () => Promise<T>, { key = "", every }: { key?: string; every?: number } = {}) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const fn = useRef(load);
  fn.current = load;
  const turn = useRef(0);

  const reload = useCallback(async () => {
    const mine = turn.current;
    try {
      const result = await fn.current();
      if (mine !== turn.current) return;
      setData(result);
      setError(null);
    } catch (e) {
      if (mine === turn.current) setError(messageOf(e));
    }
  }, []);

  useEffect(() => {
    turn.current += 1;
    setData(null);
    setError(null);
    reload();
    if (!every) return () => void (turn.current += 1);
    const refresh = () => !document.hidden && reload();
    const timer = setInterval(refresh, every);
    document.addEventListener("visibilitychange", refresh);
    return () => {
      turn.current += 1;
      clearInterval(timer);
      document.removeEventListener("visibilitychange", refresh);
    };
  }, [key, every, reload]);

  return { data, error, reload, setData };
}

/** Envoi d'un formulaire : état « en cours », message d'erreur, puis suite en cas de réussite. */
export function useSubmit<T>(run: () => Promise<T>, done: (result: T) => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const submit = async () => {
    setBusy(true);
    setError(null);
    try {
      done(await run());
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setBusy(false);
    }
  };
  return { busy, error, submit, clearError: () => setError(null) };
}
