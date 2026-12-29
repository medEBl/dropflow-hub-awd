"use client";

import { useState } from "react";
import Link from "next/link";
import { ArrowRight, CheckCircle2, Eye, EyeOff, Store, Warehouse } from "lucide-react";
import { markEntering } from "@/components/shell/Transition";
import { useSubmit } from "@/components/ui/hooks";
import { Field, SubmitButton } from "@/components/ui/kit";
import { accounts, PASSWORD_MIN, type OwnerRole } from "@/lib/accounts";

const KINDS = [
  { role: "MERCHANT" as const, icon: Store, title: "Je vends", text: "Des produits sans stock", company: "Nom de votre boutique", example: "Nour Déco" },
  { role: "SUPPLIER" as const, icon: Warehouse, title: "Je fournis", text: "Des produits aux vendeurs", company: "Nom de votre entreprise", example: "Atelier Sfax" },
];

/** Force du mot de passe : longueur, puis variété. De 0 à 3. */
const strength = (value: string) => (value.length < PASSWORD_MIN ? 0 : 1 + Number(value.length >= 12) + Number(/\d/.test(value) && /[^\w\s]|[A-Z]/.test(value)));
const STRENGTH = [`Au moins ${PASSWORD_MIN} caractères`, "Mot de passe correct", "Bon mot de passe", "Excellent mot de passe"];

export default function RegisterForm({ initialRole }: { initialRole: OwnerRole }) {
  const [role, setRole] = useState<OwnerRole>(initialRole);
  const [form, setForm] = useState({ firstName: "", lastName: "", company: "", phone: "", email: "", password: "" });
  const [visible, setVisible] = useState(false);
  const [ready, setReady] = useState(false);
  const kind = KINDS.find((k) => k.role === role)!;
  const level = strength(form.password);
  const input = (name: keyof typeof form) => ({
    id: `register-${name}`,
    name,
    required: true,
    value: form[name],
    onChange: (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [name]: e.target.value }),
    className: "df-input",
  });
  const { busy, error, submit } = useSubmit(
    () => accounts.register({ role, ...form }),
    ({ email }) => {
      setReady(true);
      markEntering();
      setTimeout(() => window.location.assign(`/api/auth/reconnect?returnTo=/dashboard&email=${encodeURIComponent(email)}`), 1500);
    }
  );

  if (ready)
    return (
      <div className="flex flex-col items-center gap-5 text-center df-pagein" role="status">
        <CheckCircle2 className="w-16 h-16" style={{ color: "var(--df-aqua)" }} />
        <h1 className="df-h-l">Votre compte est prêt</h1>
        <p className="df-p">Il ne reste qu&apos;à vous connecter avec votre mot de passe.</p>
        <span className="df-connect__bar" />
      </div>
    );
  return (
    <>
      <div className="flex flex-col gap-2">
        <h1 className="df-h-l">Créer un compte</h1>
        <p className="df-p">
          Déjà inscrit ?{" "}
          <Link href="/login" className="df-textlink" prefetch={false}>
            Se connecter
          </Link>
        </p>
      </div>
      <form
        className="flex flex-col gap-5"
        onSubmit={(e) => {
          e.preventDefault();
          submit();
        }}
      >
        <div className="grid grid-cols-2 gap-3" role="group" aria-label="Type de compte">
          {KINDS.map(({ role: value, icon: Icon, title, text }) => (
            <button key={value} type="button" className="df-choice flex flex-col gap-1" aria-pressed={role === value} onClick={() => setRole(value)}>
              <Icon className="w-5 h-5 mb-1" style={{ color: "var(--df-accent)" }} />
              <b>{title}</b>
              <span className="df-small">{text}</span>
            </button>
          ))}
        </div>
        <div className="grid grid-cols-2 gap-4">
          <Field label="Prénom" id="register-firstName">
            <input {...input("firstName")} maxLength={100} autoComplete="given-name" />
          </Field>
          <Field label="Nom" id="register-lastName">
            <input {...input("lastName")} maxLength={100} autoComplete="family-name" />
          </Field>
        </div>
        <div className="grid sm:grid-cols-2 gap-4">
          <Field label={kind.company} id="register-company">
            <input {...input("company")} maxLength={100} placeholder={kind.example} autoComplete="organization" />
          </Field>
          <Field label="Téléphone" id="register-phone">
            <input {...input("phone")} type="tel" maxLength={20} pattern="\+?[\d\s.\-]{8,20}" title="8 chiffres au moins" placeholder="20 123 456" autoComplete="tel" />
          </Field>
        </div>
        <Field label="Adresse e-mail" id="register-email">
          <input {...input("email")} type="email" maxLength={200} placeholder="vous@exemple.com" autoComplete="email" />
        </Field>
        <Field label="Mot de passe" id="register-password">
          <div className="relative">
            <input {...input("password")} type={visible ? "text" : "password"} minLength={PASSWORD_MIN} maxLength={128} autoComplete="new-password" className="df-input !pr-12" />
            <button type="button" className="absolute right-3 top-1/2 -translate-y-1/2 text-[var(--df-muted)]" onClick={() => setVisible(!visible)} aria-label={visible ? "Cacher le mot de passe" : "Afficher le mot de passe"}>
              {visible ? <EyeOff className="w-5 h-5" /> : <Eye className="w-5 h-5" />}
            </button>
          </div>
          <span className="df-strength" data-level={level}>
            <i />
            <i />
            <i />
            <span className="df-small">{STRENGTH[level]}</span>
          </span>
        </Field>
        {error && (
          <p role="alert" className="df-error">
            {error}
          </p>
        )}
        <SubmitButton busy={busy}>
          Créer mon compte <ArrowRight className="df-btn__icon" />
        </SubmitButton>
      </form>
    </>
  );
}
