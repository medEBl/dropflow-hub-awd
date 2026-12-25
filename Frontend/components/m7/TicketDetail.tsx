"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { ArrowLeft, Loader2, Lock, Send } from "lucide-react";
import { RollLabel, useEnter } from "@/components/m2/motion";
import { dateTime, ErrorBanner, money, Skeleton, Toast, type ToastMsg } from "@/components/m2/ui";
import { Field } from "@/components/m6/CreateExchangeDialog";
import { can, M7Error, PLATFORM_LABEL, tickets, type Ticket } from "@/lib/m7";
import { TicketStatusBadge } from "./ui";

/** Un ticket : la question, les réponses dans l'ordre, puis ce que votre rôle peut faire. */
export default function TicketDetail({ id, roles }: { id: string; roles: string[] }) {
  const [ticket, setTicket] = useState<Ticket | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<ToastMsg>(null);
  const [answer, setAnswer] = useState("");
  const [busy, setBusy] = useState<"reply" | "close" | null>(null);

  const load = useCallback(async () => {
    try {
      setTicket(await tickets.get(id));
      setError(null);
    } catch (e) {
      setError(e instanceof M7Error && e.status === 404 ? "Ce ticket n'existe pas, ou il ne vous est pas visible." : e instanceof Error ? e.message : "Erreur inattendue");
    }
  }, [id]);

  useEffect(() => {
    load();
    const timer = setInterval(load, 10000);
    return () => clearInterval(timer);
  }, [load]);

  /** M7 renvoie le ticket à jour après chaque action. */
  const act = async (kind: "reply" | "close", run: () => Promise<Ticket>, done: string) => {
    setBusy(kind);
    try {
      setTicket(await run());
      setToast({ kind: "success", text: done });
      if (kind === "reply") setAnswer("");
    } catch (e) {
      setToast({ kind: "error", text: e instanceof Error ? e.message : "Erreur inattendue" });
      load();
    } finally {
      setBusy(null);
    }
  };

  const root = useEnter<HTMLDivElement>();
  const closed = ticket?.status === "CLOSED";

  return (
    <div ref={root} className="flex flex-col gap-[2.5em] pt-[2em]">
      <Link href="/support" className="df-textlink inline-flex items-center gap-[0.5em] w-fit">
        <ArrowLeft className="w-[1em] h-[1em]" /> Tous les tickets
      </Link>

      {error && <ErrorBanner message={error} onRetry={load} />}
      {!ticket && !error && <Skeleton className="h-[24em]" />}

      {ticket && (
        <>
          <header data-reveal className="flex flex-col items-start gap-[1em]">
            <span className="df-eyebrow is--aqua">{PLATFORM_LABEL[ticket.platform]}</span>
            <h1 className="df-h-l max-w-full break-words">{ticket.subject}</h1>
            <TicketStatusBadge status={ticket.status} />
          </header>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-[0.75em] items-start">
            <section className="lg:col-span-8 flex flex-col gap-[0.75em]" aria-label="Conversation">
              <Message author={ticket.createdBy} at={ticket.createdAt} text={ticket.message} />
              {ticket.replies.map((reply, i) => (
                <Message key={i} author={reply.author} at={reply.repliedAt} text={reply.message} answer />
              ))}

              {closed ? (
                <p className="df-small flex items-center gap-[0.5em] py-[0.75em]">
                  <Lock className="w-[1em] h-[1em]" /> Fermé par {ticket.closedBy} le {dateTime(ticket.closedAt)}.
                </p>
              ) : can.reply(roles) ? (
                <form
                  className="df-card p-[1.75em] flex flex-col gap-[1.25em]"
                  onSubmit={(e) => {
                    e.preventDefault();
                    act("reply", () => tickets.reply(ticket.id, answer.trim()), "Réponse envoyée au marchand");
                  }}
                >
                  <Field label="Votre réponse" id="answer">
                    <textarea
                      id="answer"
                      required
                      rows={4}
                      maxLength={2000}
                      value={answer}
                      onChange={(e) => setAnswer(e.target.value)}
                      className="df-input"
                      placeholder="Ciblez les 25-34 ans et montrez le prix dans les 3 premières secondes."
                    />
                  </Field>
                  <button type="submit" disabled={busy !== null || !answer.trim()} className="df-btn is--primary self-start">
                    {busy === "reply" ? <Loader2 className="df-btn__icon animate-spin" /> : <Send className="df-btn__icon" />}
                    <RollLabel>Répondre</RollLabel>
                  </button>
                </form>
              ) : (
                ticket.replies.length === 0 && <p className="df-small py-[0.75em]">Un conseiller va vous répondre. Cette page se met à jour toute seule.</p>
              )}
            </section>

            <aside data-reveal className="df-card lg:col-span-4 p-[1.75em] flex flex-col gap-[1.5em]">
              <dl className="m6-kv">
                <dt>Marchand</dt>
                <dd className="df-mono">{ticket.merchantId}</dd>
                <dt>Budget / jour</dt>
                <dd>{money(ticket.dailyBudget, "TND")}</dd>
                <dt>Ouvert le</dt>
                <dd>{dateTime(ticket.createdAt)}</dd>
              </dl>
              {!closed && (
                <button
                  type="button"
                  disabled={busy !== null}
                  onClick={() => act("close", () => tickets.close(ticket.id), "Ticket fermé")}
                  className="df-btn is--ghost self-start"
                >
                  {busy === "close" ? <Loader2 className="df-btn__icon animate-spin" /> : <Lock className="df-btn__icon" />}
                  <RollLabel>Fermer le ticket</RollLabel>
                </button>
              )}
            </aside>
          </div>
        </>
      )}

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

function Message({ author, at, text, answer = false }: { author: string; at: string; text: string; answer?: boolean }) {
  return (
    <article className="df-card p-[1.75em] flex flex-col gap-[0.875em]">
      <div className="flex flex-wrap items-center justify-between gap-[0.5em]">
        <span className="flex items-center gap-[0.625em] font-semibold">
          {author}
          {answer && <span className="df-pill is--imported">Conseiller</span>}
        </span>
        <time className="df-mono text-[0.75em] text-[var(--df-muted)]">{dateTime(at)}</time>
      </div>
      <p className="whitespace-pre-wrap break-words leading-[1.6]">{text}</p>
    </article>
  );
}
