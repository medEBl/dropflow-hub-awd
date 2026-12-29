"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Lock, Pencil, Send, Trash2 } from "lucide-react";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { ConfirmDialog, dateTime, ErrorBanner, Live, PageHeader, Skeleton, SubmitButton, timeAgo, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName, UserName } from "@/components/ui/people";
import { ApiError } from "@/lib/http";
import { can, PLATFORM_LABEL, tickets } from "@/lib/m7";
import type { CurrentUser } from "@/lib/roles";
import CreateTicketDialog from "./CreateTicketDialog";
import { TicketStatusBadge } from "./ui";

/** Une demande de conseil, comme une conversation : la question, les réponses, puis la réponse du conseiller. */
export default function TicketDetail({ id, user }: { id: string; user: CurrentUser }) {
  const staff = can.reply(user.roles);
  const { data: ticket, error, reload, setData } = useLoad(
    () =>
      tickets.get(id).catch((e) => {
        throw e instanceof ApiError && e.status === 404 ? new Error("Cette conversation n'existe pas.") : e;
      }),
    { key: id, every: 5000 }
  );
  const [answer, setAnswer] = useState("");
  const [closing, setClosing] = useState(false);
  const [editing, setEditing] = useState(false);
  const [removing, setRemoving] = useState(false);
  const router = useRouter();
  const remove = useSubmit(() => tickets.remove(id), () => router.push("/support"));
  const [toast, setToast] = useState<ToastMsg>(null);
  const root = useEnter<HTMLDivElement>();
  const end = useRef<HTMLDivElement>(null);
  const count = ticket?.replies.length ?? 0;
  const seen = useRef(-1);
  // Nouvelle réponse reçue pendant la lecture : on l'amène à l'écran.
  useEffect(() => {
    if (seen.current >= 0 && count > seen.current) end.current?.scrollIntoView({ behavior: "smooth", block: "nearest" });
    if (ticket) seen.current = count;
  }, [count, ticket]);

  const reply = useSubmit(
    () => tickets.reply(id, answer.trim()),
    (updated) => {
      setData(updated);
      setAnswer("");
    }
  );
  const close = useSubmit(
    () => tickets.close(id),
    (updated) => {
      setData(updated);
      setClosing(false);
      setToast({ kind: "success", text: "Conversation fermée" });
    }
  );

  if (error && !ticket) return <ErrorBanner message={error} onRetry={reload} />;
  if (!ticket) return <Skeleton className="h-[28rem]" />;
  const closed = ticket.status === "CLOSED";

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader
        title={ticket.subject}
        actions={
          !closed && (
            <>
              {ticket.status === "OPEN" && can.create(user.roles) && (
                <>
                  <button type="button" className="df-btn is--ghost" onClick={() => setRemoving(true)}>
                    <Trash2 className="df-btn__icon" /> Supprimer
                  </button>
                  <button type="button" className="df-btn" onClick={() => setEditing(true)}>
                    <Pencil className="df-btn__icon" /> Modifier
                  </button>
                </>
              )}
              <button type="button" className="df-btn" onClick={() => setClosing(true)}>
                <Lock className="df-btn__icon" /> Fermer la conversation
              </button>
            </>
          )
        }
      >
        <div className="flex flex-wrap items-center gap-3 pt-1">
          <TicketStatusBadge status={ticket.status} />
          <span className="df-small">{PLATFORM_LABEL[ticket.platform]}</span>
          {ticket.dailyBudget != null && <span className="df-small">{tnd(ticket.dailyBudget)} par jour</span>}
          {staff && (
            <span className="df-small">
              <PersonName id={ticket.merchantId} />
            </span>
          )}
        </div>
      </PageHeader>
      <section data-reveal className="df-card overflow-hidden">
        <div className="df-chat p-6">
          <Message author={<UserName login={ticket.createdBy} user={user} />} at={ticket.createdAt} text={ticket.message} mine={!staff} />
          {ticket.replies.map((r, i) => (
            <Message key={i} author={staff ? <UserName login={r.author} user={user} /> : "Votre conseiller"} at={r.repliedAt} text={r.message} mine={staff} />
          ))}
          <div ref={end} />
        </div>
        <div className="border-t border-[var(--df-line)] p-5">
          {closed ? (
            <p className="df-small flex items-center gap-2">
              <Lock className="w-4 h-4" /> Fermée par <UserName login={ticket.closedBy} user={user} />, le {dateTime(ticket.closedAt)}.
            </p>
          ) : staff ? (
            <form
              className="flex flex-col gap-3"
              onSubmit={(e) => {
                e.preventDefault();
                reply.submit();
              }}
            >
              <textarea
                required
                rows={3}
                maxLength={2000}
                value={answer}
                onChange={(e) => setAnswer(e.target.value)}
                aria-label="Votre réponse"
                placeholder="Montrez le produit dans les 3 premières secondes et affichez le prix."
                className="df-input"
              />
              {reply.error && (
                <p role="alert" className="df-error">
                  {reply.error}
                </p>
              )}
              <div className="flex justify-end">
                <SubmitButton busy={reply.busy} disabled={!answer.trim()}>
                  <Send className="df-btn__icon" /> Répondre
                </SubmitButton>
              </div>
            </form>
          ) : (
            <p className="df-small flex items-center justify-between gap-4">
              {count ? "Besoin d'autre chose ? Ouvrez une nouvelle demande." : "Un conseiller va vous répondre. Vous verrez sa réponse ici."} <Live />
            </p>
          )}
        </div>
      </section>
      {editing && (
        <CreateTicketDialog
          ticket={ticket}
          onClose={() => setEditing(false)}
          onCreated={(updated) => {
            setData(updated);
            setEditing(false);
            setToast({ kind: "success", text: "Question modifiée" });
          }}
        />
      )}
      {removing && (
        <ConfirmDialog
          title="Supprimer cette question ?"
          body={remove.error ?? "Personne n'y a encore répondu. Elle disparaîtra définitivement."}
          confirmLabel="Supprimer"
          cancelLabel="Garder"
          tone="warn"
          busy={remove.busy}
          onConfirm={remove.submit}
          onClose={() => setRemoving(false)}
        />
      )}
      {closing && (
        <ConfirmDialog
          title="Fermer cette conversation ?"
          body={close.error ?? "Elle restera lisible, mais personne ne pourra plus y répondre."}
          confirmLabel="Fermer"
          cancelLabel="Garder ouverte"
          busy={close.busy}
          onConfirm={close.submit}
          onClose={() => setClosing(false)}
        />
      )}
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

function Message({ author, at, text, mine }: { author: React.ReactNode; at: string; text: string; mine: boolean }) {
  return (
    <article className={`df-bubble ${mine ? "is--mine" : ""}`}>
      <p className="df-small mb-1">
        <b className="text-[var(--df-text)]">{author}</b>, <time title={dateTime(at)}>{timeAgo(at)}</time>
      </p>
      {text}
    </article>
  );
}
