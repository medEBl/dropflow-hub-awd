"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { Ban, CheckCircle2, Headset, Loader2, Phone, PhoneIncoming, PhoneMissed, PhoneOff } from "lucide-react";
import { RollLabel, useEnter, useFlipPill } from "@/components/m2/motion";
import { EmptyState, ErrorBanner, PageHeader, Skeleton, Toast, timeAgo, type ToastMsg } from "@/components/m2/ui";
import { CALLABLE, M3Error, MAX_NO_ANSWER, orders, OUTCOME_LABEL, STATUS_META, type CallOutcome, type Order, type OrderStatus } from "@/lib/m3";
import { Field, OrderStatusBadge, Pager, tnd } from "./ui";

const PAGE_SIZE = 10;

/** Où en est l'agent avec la commande en cours. */
type Phase = "call" | "answered" | "noanswer" | "done";

const noAnswers = (o: Order) => o.attempts.filter((a) => a.outcome === "NO_ANSWER").length;

function lastOutcome(o: Order): CallOutcome | null {
  const sorted = [...o.attempts].sort((a, b) => new Date(a.attemptedAt).getTime() - new Date(b.attemptedAt).getTime());
  return sorted.length ? sorted[sorted.length - 1].outcome : null;
}

function phaseOf(o: Order, justCalled: CallOutcome | null): Phase {
  if (!CALLABLE.includes(o.status)) return "done";
  if (justCalled && justCalled !== "ANSWERED") return "noanswer";
  if (justCalled === "ANSWERED" || lastOutcome(o) === "ANSWERED") return "answered";
  return "call";
}

const message = (e: unknown) => (e instanceof Error ? e.message : "Erreur inattendue");

/**
 * Call center (modèle « Inbox / file de travail ») : la commande en cours en haut (appel → confirmation ou annulation),
 * la file d'attente en dessous, de la plus ancienne à la plus récente (l'ordre dans lequel M3 distribue les commandes).
 * L'agent est celui du jeton Keycloak : M3 le lit lui-même, le front n'envoie aucun agentId.
 */
export default function CallCenterClient({ me, initialOrderId }: { roles: string[]; me: string | null; initialOrderId: string | null }) {
  const [queue, setQueue] = useState<Order[] | null>(null);
  const [queueError, setQueueError] = useState<string | null>(null);
  const [current, setCurrent] = useState<Order | null>(null);
  const [resumed, setResumed] = useState(false);
  const [justCalled, setJustCalled] = useState<CallOutcome | null>(null);
  const [starting, setStarting] = useState(true);
  const [taking, setTaking] = useState(false);
  const [emptyQueue, setEmptyQueue] = useState(false);
  const [toast, setToast] = useState<ToastMsg>(null);
  const [filter, setFilter] = useState<OrderStatus | "ALL">("ALL");
  const [page, setPage] = useState(1);

  /** File d'attente = commandes encore à appeler, la plus ancienne d'abord. */
  const loadQueue = useCallback(async () => {
    try {
      const all = await orders.list();
      const callable = all
        .filter((o) => CALLABLE.includes(o.status))
        .sort((a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime());
      setQueue(callable);
      setQueueError(null);
      return callable;
    } catch (e) {
      setQueueError(message(e));
      return null;
    }
  }, []);

  // Au démarrage : la commande demandée (?order=), sinon celle que l'agent avait déjà commencée.
  // On ne prend JAMAIS une nouvelle commande automatiquement : seulement sur un clic.
  useEffect(() => {
    let cancelled = false;
    (async () => {
      const list = await loadQueue();
      try {
        if (initialOrderId) {
          const o = await orders.get(initialOrderId);
          if (!cancelled) setCurrent(o);
        } else if (list && me) {
          const mine = list.find((o) => o.assignedAgentId === me);
          if (mine && !cancelled) {
            setCurrent(mine);
            setResumed(true);
          }
        }
      } catch (e) {
        if (!cancelled) {
          setToast({ kind: "error", text: e instanceof M3Error && e.status === 404 ? `La commande #${initialOrderId} n'existe pas.` : message(e) });
        }
      } finally {
        if (!cancelled) setStarting(false);
      }
    })();
    const timer = setInterval(loadQueue, 10000);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [initialOrderId, me, loadQueue]);

  const open = (o: Order) => {
    setCurrent(o);
    setJustCalled(null);
    setResumed(false);
    setEmptyQueue(false);
    // Retire ?order= de l'adresse sans recharger la page (sinon le chargement initial repartirait)
    if (window.location.search) window.history.replaceState(null, "", "/call-center");
    window.scrollTo({ top: 0, behavior: "smooth" });
  };

  /** GET /api/orders/queue : M3 attribue la plus ancienne commande libre à l'agent connecté. */
  const takeNext = async () => {
    setTaking(true);
    try {
      const next = await orders.next();
      if (next) {
        open(next);
      } else {
        setCurrent(null);
        setJustCalled(null);
        setEmptyQueue(true);
      }
      await loadQueue();
    } catch (e) {
      setToast({ kind: "error", text: message(e) });
    } finally {
      setTaking(false);
    }
  };

  const openById = async (id: number) => {
    try {
      open(await orders.get(id));
    } catch (e) {
      setToast({ kind: "error", text: message(e) });
    }
  };

  /** Applique la réponse de M3 (la commande à jour) après une action réussie. */
  const applied = (o: Order, text: string, kind: "success" | "info" = "success") => {
    setCurrent(o);
    setResumed(false);
    setToast({ kind, text });
    loadQueue();
  };

  const counts = useMemo(() => {
    const c = { ALL: queue?.length ?? 0, PENDING_CALL: 0, TO_CALL_BACK: 0 } as Record<string, number>;
    queue?.forEach((o) => (c[o.status] += 1));
    return c;
  }, [queue]);

  const visible = (queue ?? []).filter((o) => filter === "ALL" || o.status === filter);
  const pages = Math.max(1, Math.ceil(visible.length / PAGE_SIZE));
  const currentPage = Math.min(page, pages);
  const shown = visible.slice((currentPage - 1) * PAGE_SIZE, currentPage * PAGE_SIZE);

  const root = useEnter<HTMLDivElement>();
  const pills = useFlipPill<HTMLDivElement>([filter, queue === null]);
  const phase = current ? phaseOf(current, justCalled) : null;

  return (
    <div ref={root} className="flex flex-col gap-[3em]">
      <PageHeader
        eyebrow="M3 · Call center"
        title="Call center"
        description="Prenez la commande suivante, appelez le client, puis confirmez-la ou annulez-la. Chaque appel est enregistré à votre nom."
        actions={
          !current ? (
            <button onClick={takeNext} disabled={taking} className="df-btn is--primary" data-magnetic>
              {taking ? <Loader2 className="df-btn__icon animate-spin" /> : <Headset className="df-btn__icon" />}
              <RollLabel>Prendre la commande suivante</RollLabel>
            </button>
          ) : undefined
        }
      />

      {/* Commande en cours */}
      <section aria-labelledby="m3-cc-current" className="flex flex-col gap-[1em]">
        <div className="flex flex-wrap items-baseline justify-between gap-[0.5em_1em]">
          <h2 id="m3-cc-current" className="df-h-s">
            Commande en cours
          </h2>
          {resumed && current && <span className="df-small">Reprise : cette commande vous était déjà attribuée.</span>}
        </div>

        {starting && <Skeleton className="h-[18em]" />}

        {!starting && !current && (
          <div className="df-card">
            <EmptyState
              icon={Headset}
              title={emptyQueue ? "La file est vide" : "Aucune commande en cours"}
              hint={
                emptyQueue
                  ? "Toutes les commandes ont été traitées. Les prochaines arriveront avec les imports de M2 ou les saisies manuelles."
                  : "Prenez la commande suivante : M3 vous attribue la plus ancienne commande de la file."
              }
              action={
                <button onClick={takeNext} disabled={taking} className="df-btn is--primary is--small">
                  {taking ? <Loader2 className="df-btn__icon animate-spin" /> : <Headset className="df-btn__icon" />}
                  <RollLabel>{emptyQueue ? "Vérifier à nouveau" : "Prendre la commande suivante"}</RollLabel>
                </button>
              }
            />
          </div>
        )}

        {current && phase && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-[0.75em] items-start">
            <CustomerCard order={current} />
            <div className="lg:col-span-5 flex flex-col gap-[0.75em]">
              {phase === "call" && (
                <CallStep
                  order={current}
                  onCalled={(o, outcome) => {
                    setJustCalled(outcome);
                    applied(
                      o,
                      outcome === "ANSWERED"
                        ? "Appel noté : client joint. Confirmez ou annulez la commande."
                        : `${OUTCOME_LABEL[outcome]} : la commande repart dans la file, à rappeler`,
                      outcome === "ANSWERED" ? "success" : "info"
                    );
                  }}
                  onError={(text) => setToast({ kind: "error", text })}
                />
              )}
              {phase === "answered" && (
                <>
                  <ConfirmForm
                    order={current}
                    onDone={(o) => {
                      setJustCalled(null);
                      applied(o, `Commande #${o.id} confirmée : stock déduit chez M1`);
                    }}
                  />
                  <ReasonForm
                    order={current}
                    title="Le client refuse la commande"
                    initial=""
                    placeholder="Le client ne veut plus de la commande"
                    onDone={(o) => {
                      setJustCalled(null);
                      applied(o, `Commande #${o.id} annulée`);
                    }}
                  />
                </>
              )}
              {phase === "noanswer" && justCalled && (
                <NoAnswerStep order={current} outcome={justCalled} taking={taking} onNext={takeNext}>
                  {noAnswers(current) >= MAX_NO_ANSWER && (
                    <ReasonForm
                      order={current}
                      title="Le client est injoignable"
                      initial={`Client injoignable après ${MAX_NO_ANSWER} appels`}
                      placeholder=""
                      onDone={(o) => {
                        setJustCalled(null);
                        applied(o, `Commande #${o.id} annulée`);
                      }}
                    />
                  )}
                </NoAnswerStep>
              )}
              {phase === "done" && <DoneStep order={current} taking={taking} onNext={takeNext} />}
            </div>
          </div>
        )}
      </section>

      {/* File d'attente */}
      <section aria-labelledby="m3-cc-queue" className="flex flex-col gap-[1em]">
        <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-[1em]">
          <div className="flex flex-col gap-[0.5em]">
            <h2 id="m3-cc-queue" className="df-h-s">
              File d&apos;attente
            </h2>
            <p className="df-small">De la plus ancienne à la plus récente : c&apos;est l&apos;ordre dans lequel M3 distribue les commandes.</p>
          </div>
          <div ref={pills} className="df-seg is--light overflow-x-auto" role="tablist" aria-label="Statut">
            <span data-flip-bg className="df-seg__bg" />
            {(["ALL", "PENDING_CALL", "TO_CALL_BACK"] as const).map((s) => (
              <button
                key={s}
                role="tab"
                aria-selected={filter === s}
                data-flip-item
                data-flip-active={filter === s ? "" : undefined}
                onClick={() => {
                  setFilter(s);
                  setPage(1);
                }}
                className="df-seg__item"
              >
                <span className="df-seg__label">
                  {s === "ALL" ? "Toutes" : STATUS_META[s].label}
                  <span className="df-seg__count">{counts[s]}</span>
                </span>
              </button>
            ))}
          </div>
        </div>

        {queueError && <ErrorBanner message={queueError} onRetry={loadQueue} />}

        <div className="df-card overflow-hidden">
          {queue === null && !queueError && (
            <div className="p-[1.5em] flex flex-col gap-[0.75em]">
              {Array.from({ length: 4 }).map((_, i) => (
                <Skeleton key={i} className="h-[1.5em]" />
              ))}
            </div>
          )}
          {queue !== null && shown.length === 0 && (
            <EmptyState icon={Headset} title="Aucune commande à appeler" hint="La file se remplit avec les imports de M2 et les commandes saisies à la main." />
          )}
          {shown.length > 0 && (
            <ul className="m3-inbox">
              {shown.map((o) => {
                const isCurrent = o.id === current?.id;
                return (
                  <li key={o.id} className={isCurrent ? "is--current" : ""}>
                    <div className="min-w-0 flex flex-col gap-[0.375em]">
                      <div className="flex items-center gap-[0.75em] min-w-0">
                        <OrderStatusBadge status={o.status} />
                        <span className="m3-inbox__title">
                          #{o.id} · {o.customer?.fullName ?? "—"}
                        </span>
                      </div>
                      <span className="df-small df-mono">
                        {o.customer?.phone} · {noAnswers(o)} sans réponse · {tnd(o.totalAmount)}
                      </span>
                    </div>
                    <span className="df-small m3-inbox__meta">{o.assignedAgentId ? `Prise par ${o.assignedAgentId}` : "Libre"}</span>
                    <span className="df-small m3-inbox__meta">{timeAgo(o.createdAt)}</span>
                    <button type="button" className="df-btn is--ghost is--small" disabled={isCurrent} onClick={() => openById(o.id)}>
                      <RollLabel>{isCurrent ? "En cours" : "Traiter"}</RollLabel>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
          <Pager page={currentPage} pages={pages} total={visible.length} onPage={setPage} />
        </div>
      </section>

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}

/** Ce que l'agent a sous les yeux pendant l'appel : le client, le numéro, ce qu'il a commandé. */
function CustomerCard({ order: o }: { order: Order }) {
  const phone = o.customer?.phone ?? "";
  return (
    <div className="df-card lg:col-span-7 p-[2em] flex flex-col gap-[1.5em]">
      <div className="flex flex-wrap items-start justify-between gap-[1em]">
        <div className="flex flex-col gap-[0.5em] min-w-0">
          <span className="df-eyebrow is--aqua">
            Commande #{o.id} · {o.source === "MANUAL" ? "saisie manuelle" : `importée de ${o.source}`}
          </span>
          <h3 className="df-h-m">{o.customer?.fullName ?? "—"}</h3>
        </div>
        <OrderStatusBadge status={o.status} />
      </div>

      {phone && (
        <a href={`tel:${phone.replace(/\s+/g, "")}`} className="m3-phone" title="Appeler le client">
          <Phone className="w-[0.8em] h-[0.8em]" />
          {phone}
        </a>
      )}

      <dl className="m3-kv">
        <dt>Adresse</dt>
        <dd>{o.customer?.address || "— (à demander au client)"}</dd>
        <dt>Ville</dt>
        <dd>{o.customer?.city || "—"}</dd>
        <dt>Marchand</dt>
        <dd className="df-mono">{o.merchantId}</dd>
        <dt>Reçue</dt>
        <dd>{timeAgo(o.createdAt)}</dd>
        <dt>Sans réponse</dt>
        <dd className="df-mono">
          {noAnswers(o)} / {MAX_NO_ANSWER}
        </dd>
      </dl>

      <div className="overflow-x-auto border border-[var(--df-line)] rounded-[0.75em]">
        <table className="df-table">
          <thead>
            <tr>
              <th scope="col">Produit</th>
              <th scope="col">SKU</th>
              <th scope="col">Qté</th>
              <th scope="col">Prix</th>
            </tr>
          </thead>
          <tbody>
            {o.items.map((i) => (
              <tr key={i.id}>
                <td className="df-mono">{i.productId}</td>
                <td className="df-mono">{i.variantSku ?? <span style={{ color: "var(--df-coral)" }}>manquant</span>}</td>
                <td className="df-mono">{i.quantity}</td>
                <td className="df-mono">{tnd(i.sellingPrice)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-[1em]">
        <span className="df-small">
          À encaisser à la livraison : <span className="df-mono text-[var(--df-text)]">{tnd(o.totalAmount)}</span>
        </span>
        <Link href={`/orders/${o.id}`} className="df-textlink !text-[0.875em]">
          Voir la fiche complète
        </Link>
      </div>
    </div>
  );
}

/** Étape 1 : noter le résultat de l'appel (POST /api/orders/{id}/calls). */
function CallStep({ order, onCalled, onError }: { order: Order; onCalled: (o: Order, outcome: CallOutcome) => void; onError: (text: string) => void }) {
  const [busy, setBusy] = useState<CallOutcome | null>(null);
  const call = async (outcome: CallOutcome) => {
    setBusy(outcome);
    try {
      onCalled(await orders.call(order.id, outcome), outcome);
    } catch (e) {
      onError(message(e));
    } finally {
      setBusy(null);
    }
  };
  const buttons: { outcome: CallOutcome; icon: typeof Phone; tone: string }[] = [
    { outcome: "ANSWERED", icon: PhoneIncoming, tone: "is--primary" },
    { outcome: "NO_ANSWER", icon: PhoneMissed, tone: "is--ghost" },
    { outcome: "WRONG_NUMBER", icon: PhoneOff, tone: "is--ghost" },
  ];
  return (
    <div className="df-card p-[2em] flex flex-col gap-[1.25em]">
      <span className="df-eyebrow">Étape 1 sur 2</span>
      <h3 className="df-h-s">Appelez le client, puis notez le résultat</h3>
      <p className="df-small">
        Appels sans réponse : <span className="df-mono text-[var(--df-text)]">{noAnswers(order)} / {MAX_NO_ANSWER}</span>. Au {MAX_NO_ANSWER}
        <sup>e</sup>, la commande peut être annulée.
      </p>
      <div className="flex flex-col gap-[0.5em]">
        {buttons.map(({ outcome, icon: Icon, tone }) => (
          <button key={outcome} type="button" className={`df-btn ${tone} is--block`} disabled={busy !== null} onClick={() => call(outcome)}>
            {busy === outcome ? <Loader2 className="df-btn__icon animate-spin" /> : <Icon className="df-btn__icon" />}
            <RollLabel>{OUTCOME_LABEL[outcome]}</RollLabel>
          </button>
        ))}
      </div>
    </div>
  );
}

/** Étape 2 (client joint) : confirmer (PUT /confirm). M3 demande d'abord à M1 de déduire le stock. */
function ConfirmForm({ order, onDone }: { order: Order; onDone: (o: Order) => void }) {
  const [address, setAddress] = useState(order.customer?.address ?? "");
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <form
      className="df-card p-[2em] flex flex-col gap-[1.25em]"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        setError(null);
        try {
          onDone(await orders.confirm(order.id, address.trim(), notes.trim() || undefined));
        } catch (err) {
          setError(message(err));
        } finally {
          setBusy(false);
        }
      }}
    >
      <span className="df-eyebrow is--aqua">Étape 2 sur 2 · le client a répondu</span>
      <h3 className="df-h-s flex items-center gap-[0.5em]">
        <CheckCircle2 className="w-[1.1em] h-[1.1em]" style={{ color: "var(--df-aqua)" }} /> Confirmer la commande
      </h3>
      <Field label="Adresse vérifiée avec le client" id="m3-verified-address">
        <input
          id="m3-verified-address"
          required
          maxLength={255}
          value={address}
          onChange={(e) => {
            setAddress(e.target.value);
            setError(null);
          }}
          className="df-input"
        />
      </Field>
      <Field label="Notes (facultatif)" id="m3-confirm-notes">
        <textarea id="m3-confirm-notes" rows={2} maxLength={500} value={notes} onChange={(e) => setNotes(e.target.value)} placeholder="Livrer après 17 h" className="df-input" />
      </Field>
      <p className="df-small">M3 demande à M1 de déduire le stock de chaque article. Si M1 refuse, la commande reste à appeler.</p>
      {error && (
        <p role="alert" className="df-small" style={{ color: "var(--df-coral)" }}>
          La commande n&apos;est pas confirmée : {error}
        </p>
      )}
      <button type="submit" disabled={busy} className="df-btn is--primary self-start">
        {busy && <Loader2 className="df-btn__icon animate-spin" />}
        <RollLabel>{`Confirmer la commande #${order.id}`}</RollLabel>
      </button>
    </form>
  );
}

/** Annulation (PUT /cancel), avec un motif : refus du client, ou client injoignable après 3 appels. */
function ReasonForm({
  order,
  title,
  initial,
  placeholder,
  onDone,
}: {
  order: Order;
  title: string;
  initial: string;
  placeholder: string;
  onDone: (o: Order) => void;
}) {
  const [reason, setReason] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const id = `m3-reason-${initial ? "unreachable" : "refused"}`;
  return (
    <form
      className="df-card p-[2em] flex flex-col gap-[1.25em]"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        setError(null);
        try {
          onDone(await orders.cancel(order.id, reason.trim()));
        } catch (err) {
          setError(message(err));
        } finally {
          setBusy(false);
        }
      }}
    >
      <h3 className="df-h-s flex items-center gap-[0.5em]">
        <Ban className="w-[1.1em] h-[1.1em]" style={{ color: "var(--df-coral)" }} /> {title}
      </h3>
      <Field label="Motif de l'annulation" id={id}>
        <input
          id={id}
          required
          maxLength={500}
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
            setError(null);
          }}
          placeholder={placeholder}
          className="df-input"
        />
      </Field>
      <p className="df-small">L&apos;annulation est définitive. Si M1 avait déjà déduit du stock, il le rend en recevant ORDER_CANCELLED.</p>
      {error && (
        <p role="alert" className="df-small" style={{ color: "var(--df-coral)" }}>
          La commande n&apos;est pas annulée : {error}
        </p>
      )}
      <button type="submit" disabled={busy} className="df-btn is--warn self-start">
        {busy && <Loader2 className="df-btn__icon animate-spin" />}
        <RollLabel>{`Annuler la commande #${order.id}`}</RollLabel>
      </button>
    </form>
  );
}

/** Pas de réponse / mauvais numéro : la commande repart dans la file (À rappeler). */
function NoAnswerStep({
  order,
  outcome,
  taking,
  onNext,
  children,
}: {
  order: Order;
  outcome: CallOutcome;
  taking: boolean;
  onNext: () => void;
  children?: React.ReactNode;
}) {
  return (
    <>
      <div className="df-card p-[2em] flex flex-col gap-[1.25em]">
        <span className="df-eyebrow">Appel enregistré</span>
        <h3 className="df-h-s">{OUTCOME_LABEL[outcome]}</h3>
        <p className="df-small">
          La commande repart dans la file, au statut « À rappeler ». Appels sans réponse :{" "}
          <span className="df-mono text-[var(--df-text)]">
            {noAnswers(order)} / {MAX_NO_ANSWER}
          </span>
          .
        </p>
        <button type="button" onClick={onNext} disabled={taking} className="df-btn is--primary self-start">
          {taking ? <Loader2 className="df-btn__icon animate-spin" /> : <Headset className="df-btn__icon" />}
          <RollLabel>Commande suivante</RollLabel>
        </button>
      </div>
      {children}
    </>
  );
}

/** Commande confirmée, annulée ou déjà clôturée : plus d'appel possible. */
function DoneStep({ order, taking, onNext }: { order: Order; taking: boolean; onNext: () => void }) {
  const text: Partial<Record<OrderStatus, string>> = {
    CONFIRMED: "M1 a déduit le stock de chaque article. ORDER_CONFIRMED part sur RabbitMQ : M4 va préparer la livraison.",
    CANCELLED: "ORDER_CANCELLED part sur RabbitMQ : M1 rend le stock qu'il avait déduit, s'il y en avait.",
    CLOSED: "Cette commande est déjà livrée : plus aucun appel n'est possible.",
  };
  return (
    <div className="df-card p-[2em] flex flex-col gap-[1.25em]">
      <span className="df-eyebrow">Commande traitée</span>
      <h3 className="df-h-s flex items-center gap-[0.5em]">
        {order.status === "CANCELLED" ? (
          <Ban className="w-[1.1em] h-[1.1em]" style={{ color: "var(--df-coral)" }} />
        ) : (
          <CheckCircle2 className="w-[1.1em] h-[1.1em]" style={{ color: "var(--df-aqua)" }} />
        )}
        Commande {STATUS_META[order.status].label.toLowerCase()}
      </h3>
      <p className="df-small">{text[order.status]}</p>
      <div className="flex flex-wrap gap-[0.5em]">
        <button type="button" onClick={onNext} disabled={taking} className="df-btn is--primary">
          {taking ? <Loader2 className="df-btn__icon animate-spin" /> : <Headset className="df-btn__icon" />}
          <RollLabel>Commande suivante</RollLabel>
        </button>
        <Link href={`/orders/${order.id}`} className="df-btn is--ghost">
          <RollLabel>Voir la fiche</RollLabel>
        </Link>
      </div>
    </div>
  );
}
