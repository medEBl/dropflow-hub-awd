"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { Ban, CheckCircle2, Headset, Loader2, MapPin, MessageCircle, Phone, PhoneCall, PhoneForwarded, PhoneIncoming, PhoneMissed, PhoneOff, Timer } from "lucide-react";
import { ItemName, useProducts } from "@/components/m1/catalog";
import { useLoad, useSubmit } from "@/components/ui/hooks";
import { EmptyState, ErrorBanner, Field, messageOf, PageHeader, Pager, plural, Segments, Skeleton, StatCard, SubmitButton, timeAgo, tnd, Toast, type ToastMsg } from "@/components/ui/kit";
import { useEnter } from "@/components/ui/motion";
import { PersonName } from "@/components/ui/people";
import { ApiError } from "@/lib/http";
import { CALLABLE, MAX_NO_ANSWER, orders, OUTCOME_LABEL, STATUS_META, type CallOutcome, type Order, type OrderStatus } from "@/lib/m3";
import type { CurrentUser } from "@/lib/roles";
import { noAnswers, OrderStatusBadge } from "./ui";

const PAGE_SIZE = 10;
/** Où en est l'agent avec la commande en cours. */
type Phase = "call" | "answered" | "missed" | "done";

function phaseOf(o: Order, justCalled: CallOutcome | null): Phase {
  if (!CALLABLE.includes(o.status)) return "done";
  if (justCalled) return justCalled === "ANSWERED" ? "answered" : "missed";
  const last = [...o.attempts].sort((a, b) => new Date(b.attemptedAt).getTime() - new Date(a.attemptedAt).getTime())[0];
  return last?.outcome === "ANSWERED" ? "answered" : "call";
}

const isToday = (iso: string) => new Date(iso).toDateString() === new Date().toDateString();

/** Poste de l'agent : la commande en cours (appeler, puis confirmer ou annuler) et la file d'attente, la plus ancienne d'abord. */
export default function CallCenterClient({ user, initialOrderId }: { user: CurrentUser; initialOrderId: string | null }) {
  const { data: all, error, reload } = useLoad(() => orders.list(), { every: 10000 });
  const queue = useMemo(
    () => all?.filter((o) => CALLABLE.includes(o.status)).sort((a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()) ?? null,
    [all]
  );
  const [current, setCurrent] = useState<Order | null>(null);
  const [justCalled, setJustCalled] = useState<CallOutcome | null>(null);
  const [ready, setReady] = useState(false);
  const [taking, setTaking] = useState(false);
  const [filter, setFilter] = useState<OrderStatus | "ALL">("ALL");
  const [page, setPage] = useState(1);
  const [toast, setToast] = useState<ToastMsg>(null);
  const root = useEnter<HTMLDivElement>();
  const fail = (e: unknown) => setToast({ kind: "error", text: e instanceof ApiError && e.status === 404 ? "Cette commande n'existe pas." : messageOf(e) });

  // À l'ouverture : la commande demandée, sinon celle que l'agent avait déjà commencée. Jamais une nouvelle sans un clic.
  const started = useRef(false);
  useEffect(() => {
    if (started.current || (!queue && !initialOrderId)) return;
    started.current = true;
    if (!initialOrderId) {
      setCurrent(queue!.find((o) => o.assignedAgentId === user.username) ?? null);
      setReady(true);
      return;
    }
    orders
      .get(initialOrderId)
      .then(setCurrent, fail)
      .finally(() => setReady(true));
  }, [queue, initialOrderId, user.username]);

  const open = (o: Order | null) => {
    setCurrent(o);
    setJustCalled(null);
    if (window.location.search) window.history.replaceState(null, "", "/call-center");
    window.scrollTo({ top: 0, behavior: "smooth" });
  };
  const takeNext = async () => {
    setTaking(true);
    try {
      const next = await orders.next();
      open(next);
      if (!next) setToast({ kind: "info", text: "Tous les clients ont été appelés" });
      await reload();
    } catch (e) {
      fail(e);
    } finally {
      setTaking(false);
    }
  };
  /** La commande revient à jour après chaque action. */
  const applied = (o: Order, text: string, kind: "success" | "info" = "success") => {
    setCurrent(o);
    setToast({ kind, text });
    reload();
  };
  const treated = (o: Order, text: string) => {
    setJustCalled(null);
    applied(o, text);
  };

  const count = (s: OrderStatus) => queue && queue.filter((o) => o.status === s).length;
  const mine = all && all.flatMap((o) => o.attempts).filter((a) => a.agentId === user.username && isToday(a.attemptedAt)).length;
  const visible = queue?.filter((o) => filter === "ALL" || o.status === filter) ?? [];
  const pages = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const currentPage = Math.min(page, pages);
  const phase = current && phaseOf(current, justCalled);

  const nextButton = (
    <button type="button" onClick={takeNext} disabled={taking} className="df-btn is--primary">
      {taking ? <Loader2 className="df-btn__icon animate-spin" /> : <Headset className="df-btn__icon" />} Commande suivante
    </button>
  );

  return (
    <div ref={root} className="flex flex-col gap-7">
      <PageHeader icon={Headset} title="Confirmation des commandes" description="Appelez le client, vérifiez son adresse, puis confirmez ou annulez." actions={nextButton} />
      <div className="df-stats">
        <StatCard label="À appeler" value={count("PENDING_CALL")} icon={PhoneCall} color="var(--df-sky)" />
        <StatCard label="À rappeler" value={count("TO_CALL_BACK")} icon={PhoneForwarded} color="var(--df-amber)" />
        <StatCard label="Vos appels aujourd'hui" value={mine} icon={Headset} color="var(--df-aqua)" />
      </div>
      {error && <ErrorBanner message={error} onRetry={reload} />}

      {!ready && !error && <Skeleton className="h-80" />}
      {ready && !current && (
        <div className="df-card">
          {queue?.length === 0 ? (
            <EmptyState icon={CheckCircle2} title="Tous les clients ont été appelés" hint="Les prochaines commandes apparaîtront ici dès leur arrivée." />
          ) : (
            <EmptyState icon={Headset} title="Prêt à appeler ?" hint="Prenez la commande suivante : la plus ancienne vous est attribuée." action={nextButton} />
          )}
        </div>
      )}
      {current && phase && (
        <section aria-label="Commande en cours" className="grid lg:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)] gap-6 items-start">
          <CustomerCard order={current} user={user} />
          <div key={`${current.id}-${phase}`} className="flex flex-col gap-6 df-pagein">
            {phase === "call" && (
              <CallStep
                order={current}
                onError={fail}
                onCalled={(o, outcome) => {
                  setJustCalled(outcome);
                  applied(o, outcome === "ANSWERED" ? "Client joint : confirmez ou annulez la commande" : "Appel noté, la commande sera à rappeler", outcome === "ANSWERED" ? "success" : "info");
                }}
              />
            )}
            {phase === "answered" && (
              <>
                <ConfirmForm order={current} onDone={(o) => treated(o, `Commande #${o.id} confirmée`)} />
                <CancelForm order={current} title="Le client refuse" onDone={(o) => treated(o, `Commande #${o.id} annulée`)} />
              </>
            )}
            {phase === "missed" && (
              <>
                <div className="df-card p-6 flex flex-col items-start gap-4">
                  <h2 className="df-h-m">{OUTCOME_LABEL[justCalled!]}</h2>
                  <p className="df-p">
                    La commande reste dans la file, à rappeler plus tard. {plural(noAnswers(current), "appel")} sans réponse sur {MAX_NO_ANSWER}.
                  </p>
                  {nextButton}
                </div>
                {noAnswers(current) >= MAX_NO_ANSWER && (
                  <CancelForm order={current} title="Client injoignable" initial={`Client injoignable après ${MAX_NO_ANSWER} appels`} onDone={(o) => treated(o, `Commande #${o.id} annulée`)} />
                )}
              </>
            )}
            {phase === "done" && <DoneCard order={current} next={nextButton} />}
          </div>
        </section>
      )}

      <section className="flex flex-col gap-4">
        <div className="df-toolbar">
          <h2 className="df-h-m">File d&apos;attente</h2>
          <Segments
            label="Statut"
            value={filter}
            onChange={(f) => {
              setFilter(f);
              setPage(1);
            }}
            options={[
              { id: "ALL", label: "Toutes", count: queue?.length },
              { id: "PENDING_CALL", label: STATUS_META.PENDING_CALL.label, count: count("PENDING_CALL") ?? undefined },
              { id: "TO_CALL_BACK", label: STATUS_META.TO_CALL_BACK.label, count: count("TO_CALL_BACK") ?? undefined },
            ]}
          />
        </div>
        <div className="df-card overflow-hidden">
          {!queue && !error && <Skeleton className="h-48 !rounded-none" />}
          {queue && visible.length === 0 && <EmptyState icon={CheckCircle2} title="Personne à appeler" />}
          <ul className="df-inbox">
            {visible.slice((currentPage - 1) * PAGE_SIZE, currentPage * PAGE_SIZE).map((o) => {
              const active = o.id === current?.id;
              return (
                <li key={o.id} className={active ? "is--current" : ""}>
                  <div className="min-w-0">
                    <p className="df-inbox__title">{o.customer?.fullName ?? `Commande #${o.id}`}</p>
                    <p className="df-small">
                      #{o.id}, {tnd(o.totalAmount)}
                      {noAnswers(o) > 0 && `, ${noAnswers(o)} sans réponse`}
                    </p>
                  </div>
                  <span className="df-inbox__meta">
                    <OrderStatusBadge status={o.status} />
                  </span>
                  <span className="df-small df-inbox__meta">{o.assignedAgentId && o.assignedAgentId !== user.username ? `Avec ${o.assignedAgentId}` : timeAgo(o.createdAt)}</span>
                  <button type="button" className="df-btn is--small" disabled={active} onClick={() => orders.get(o.id).then(open, fail)}>
                    {active ? "En cours" : "Ouvrir"}
                  </button>
                </li>
              );
            })}
          </ul>
          {pages > 1 && <Pager page={currentPage} pages={pages} total={plural(visible.length, "commande")} onPage={setPage} />}
        </div>
      </section>
      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** Ce que l'agent a sous les yeux pendant l'appel : le numéro, la phrase d'accueil, l'adresse, les articles. */
function CustomerCard({ order: o, user }: { order: Order; user: CurrentUser }) {
  const known = useProducts(o.items.map((i) => i.productId));
  const phone = o.customer?.phone ?? "";
  const [startedAt, setStartedAt] = useState<number | null>(null);
  useEffect(() => setStartedAt(null), [o.id, o.attempts.length]);
  return (
    <div className="df-card p-6 flex flex-col gap-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="df-small">Commande #{o.id}</p>
          <h2 className="df-h-l break-words">{o.customer?.fullName ?? "Client"}</h2>
        </div>
        <OrderStatusBadge status={o.status} />
      </div>
      {phone && (
        <div className="flex flex-wrap items-center gap-4">
          <a href={`tel:${phone.replace(/\s+/g, "")}`} className="df-phone" onClick={() => setStartedAt(Date.now())}>
            <Phone /> {phone}
          </a>
          {startedAt && <CallTimer since={startedAt} />}
        </div>
      )}
      <p className="flex gap-3 rounded-2xl p-4 bg-[var(--df-raised)] text-[0.9375rem]">
        <MessageCircle className="w-5 h-5 shrink-0 text-[var(--df-muted)]" />
        <span>
          « Bonjour{o.customer ? ` ${o.customer.fullName}` : ""}, ici {user.name}. Je vous appelle pour votre commande de {tnd(o.totalAmount)}, à payer à la livraison. Est-ce que vous confirmez ? »
        </span>
      </p>
      <p className="flex items-start gap-3 text-[0.9375rem] font-semibold">
        <MapPin className="w-5 h-5 shrink-0 text-[var(--df-muted)]" />
        {[o.customer?.address, o.customer?.city].filter(Boolean).join(", ") || "Adresse à demander au client"}
      </p>
      <ul className="flex flex-col divide-y divide-[var(--df-line)] border-y border-[var(--df-line)]">
        {o.items.map((i) => (
          <li key={i.id} className="flex items-center justify-between gap-4 py-3">
            <ItemName product={known.get(i.productId)} sku={i.variantSku} fallback={i.productId} />
            <span className="text-right whitespace-nowrap text-[0.9375rem]">
              {i.quantity} × <b>{tnd(i.sellingPrice)}</b>
            </span>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <span className="df-small">
          Vendu par <PersonName id={o.merchantId} />, reçue {timeAgo(o.createdAt)}
        </span>
        <Link href={`/orders/${o.id}`} className="df-textlink">
          Voir la commande
        </Link>
      </div>
    </div>
  );
}

function CallTimer({ since }: { since: number }) {
  const [now, setNow] = useState(since);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  const s = Math.floor((now - since) / 1000);
  return (
    <span className="flex items-center gap-2 font-bold tabular-nums" aria-label="Durée de l'appel">
      <Timer className="w-5 h-5" style={{ color: "var(--df-aqua)" }} /> {Math.floor(s / 60)}:{String(s % 60).padStart(2, "0")}
    </span>
  );
}

const OUTCOMES: { outcome: CallOutcome; icon: typeof Phone; hint: string; color: string }[] = [
  { outcome: "ANSWERED", icon: PhoneIncoming, hint: "Il répond : confirmez ou annulez avec lui", color: "var(--df-aqua)" },
  { outcome: "NO_ANSWER", icon: PhoneMissed, hint: "La commande sera à rappeler", color: "var(--df-amber)" },
  { outcome: "WRONG_NUMBER", icon: PhoneOff, hint: "Le numéro n'est pas celui du client", color: "var(--df-coral)" },
];

function CallStep({ order, onCalled, onError }: { order: Order; onCalled: (o: Order, outcome: CallOutcome) => void; onError: (e: unknown) => void }) {
  const [busy, setBusy] = useState<CallOutcome | null>(null);
  const call = async (outcome: CallOutcome) => {
    setBusy(outcome);
    try {
      onCalled(await orders.call(order.id, outcome), outcome);
    } catch (e) {
      onError(e);
    } finally {
      setBusy(null);
    }
  };
  return (
    <div className="df-card p-6 flex flex-col gap-4">
      <div>
        <h2 className="df-h-m">Comment s&apos;est passé l&apos;appel ?</h2>
        {noAnswers(order) > 0 && (
          <p className="df-small mt-1">
            Déjà {plural(noAnswers(order), "appel")} sans réponse sur {MAX_NO_ANSWER}.
          </p>
        )}
      </div>
      {OUTCOMES.map(({ outcome, icon: Icon, hint, color }) => (
        <button key={outcome} type="button" className="df-choice flex items-center gap-4" disabled={busy !== null} onClick={() => call(outcome)}>
          <span className="grid place-items-center w-11 h-11 rounded-xl shrink-0" style={{ color, background: `color-mix(in srgb, ${color} 14%, transparent)` }}>
            {busy === outcome ? <Loader2 className="w-5 h-5 animate-spin" /> : <Icon className="w-5 h-5" />}
          </span>
          <span>
            <b className="block">{OUTCOME_LABEL[outcome]}</b>
            <span className="df-small">{hint}</span>
          </span>
        </button>
      ))}
    </div>
  );
}

function ConfirmForm({ order, onDone }: { order: Order; onDone: (o: Order) => void }) {
  const [address, setAddress] = useState(order.customer?.address ?? "");
  const [notes, setNotes] = useState("");
  const { busy, error, submit } = useSubmit(() => orders.confirm(order.id, address.trim(), notes.trim() || undefined), onDone);
  return (
    <form
      className="df-card p-6 flex flex-col items-stretch gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
    >
      <h2 className="df-h-m flex items-center gap-2.5">
        <CheckCircle2 className="w-6 h-6" style={{ color: "var(--df-aqua)" }} /> Le client confirme
      </h2>
      <Field label="Adresse de livraison" id="confirm-address" hint="Relisez-la avec le client.">
        <input id="confirm-address" required maxLength={255} value={address} onChange={(e) => setAddress(e.target.value)} className="df-input" />
      </Field>
      <Field label="Remarque pour la livraison" id="confirm-notes">
        <textarea id="confirm-notes" rows={2} maxLength={500} value={notes} onChange={(e) => setNotes(e.target.value)} placeholder="Livrer après 17 h" className="df-input" />
      </Field>
      {error && (
        <p role="alert" className="df-error">
          {error}
        </p>
      )}
      <SubmitButton busy={busy}>Confirmer la commande</SubmitButton>
    </form>
  );
}

function CancelForm({ order, title, initial = "", onDone }: { order: Order; title: string; initial?: string; onDone: (o: Order) => void }) {
  const [reason, setReason] = useState(initial);
  const { busy, error, submit } = useSubmit(() => orders.cancel(order.id, reason.trim()), onDone);
  return (
    <form
      className="df-card p-6 flex flex-col items-stretch gap-4"
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
    >
      <h2 className="df-h-s flex items-center gap-2.5">
        <Ban className="w-5 h-5" style={{ color: "var(--df-coral)" }} /> {title}
      </h2>
      <Field label="Raison de l'annulation" id="cancel-reason">
        <input id="cancel-reason" required maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Le client a changé d'avis" className="df-input" />
      </Field>
      {error && (
        <p role="alert" className="df-error">
          {error}
        </p>
      )}
      <SubmitButton busy={busy} tone="warn">
        Annuler la commande
      </SubmitButton>
    </form>
  );
}

function DoneCard({ order, next }: { order: Order; next: React.ReactNode }) {
  const cancelled = order.status === "CANCELLED";
  return (
    <div className="df-card p-6 flex flex-col items-start gap-4">
      <span className="grid place-items-center w-14 h-14 rounded-2xl" style={{ background: cancelled ? "var(--df-coral-soft)" : "var(--df-aqua-soft)", color: cancelled ? "var(--df-coral)" : "var(--df-aqua)" }}>
        {cancelled ? <Ban className="w-7 h-7" /> : <CheckCircle2 className="w-7 h-7" />}
      </span>
      <h2 className="df-h-m">Commande {STATUS_META[order.status].label.toLowerCase()}</h2>
      <p className="df-p">
        {cancelled ? "Les articles sont de nouveau disponibles à la vente." : order.status === "CLOSED" ? "Cette commande a déjà été livrée." : "Le stock est mis de côté et l'équipe de livraison prépare le colis."}
      </p>
      {next}
    </div>
  );
}
