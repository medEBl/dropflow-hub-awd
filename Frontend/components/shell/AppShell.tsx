"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Bell, CheckCircle2, ChevronRight, LogOut, Menu, Moon, PanelLeftClose, PanelLeftOpen, Settings, Sun, Wallet, X } from "lucide-react";
import { Logo } from "@/components/ui/Logo";
import { PointerGlow } from "@/components/ui/motion";
import { Toast, money } from "@/components/ui/kit";
import { CatalogAccess } from "@/components/m1/catalog";
import { can as canProducts } from "@/lib/m1";
import { roleLabel, type CurrentUser } from "@/lib/roles";
import { crumbs, navFor } from "./nav";
import { useTheme } from "./theme";
import { Curtain } from "./Transition";
import { TasksContext, useTasks } from "./useTasks";

export const initials = (name: string) =>
  name
    .split(/[\s.@_-]+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toUpperCase())
    .join("") || "?";

/** Menu déroulant : se ferme au clic dehors, à Échap et au changement de page. */
function Popover({ label, button, children, className = "" }: { label: string; button: React.ReactNode; children: React.ReactNode; className?: string }) {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const pathname = usePathname();
  useEffect(() => setOpen(false), [pathname]);
  useEffect(() => {
    if (!open) return;
    const onDown = (e: PointerEvent) => !root.current?.contains(e.target as Node) && setOpen(false);
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    window.addEventListener("pointerdown", onDown);
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("pointerdown", onDown);
      window.removeEventListener("keydown", onKey);
    };
  }, [open]);
  return (
    <div ref={root} className="df-pop">
      <button type="button" className={className} onClick={() => setOpen((o) => !o)} aria-expanded={open} aria-label={label}>
        {button}
      </button>
      {open && <div className="df-pop__panel">{children}</div>}
    </div>
  );
}

export default function AppShell({ user, children }: { user: CurrentUser; children: React.ReactNode }) {
  const pathname = usePathname();
  const groups = useMemo(() => navFor(user.roles), [user.roles]);
  const { tasks, balance, news, clearNews } = useTasks(user);
  const [theme, setTheme] = useTheme();
  const [collapsed, setCollapsed] = useState(false);
  const [open, setOpen] = useState(false);
  const [leaving, setLeaving] = useState(false);

  useEffect(() => setCollapsed(localStorage.getItem("df-menu") === "small"), []);
  useEffect(() => setOpen(false), [pathname]);

  const items = groups.flatMap((group) => group.items);
  const { parent, current } = crumbs(pathname, items);
  const pending = (tasks ?? []).filter((task) => task.count > 0);

  const toggleMenu = () => {
    if (window.matchMedia("(max-width: 1023px)").matches) return setOpen((o) => !o);
    localStorage.setItem("df-menu", collapsed ? "large" : "small");
    setCollapsed(!collapsed);
  };
  const signOut = () => {
    setLeaving(true);
    setTimeout(() => window.location.assign("/api/auth/logout"), 650);
  };

  return (
    <div className="df-app" data-collapsed={collapsed} data-open={open}>
      <PointerGlow />
      <Curtain name={user.name.split(" ")[0]} leaving={leaving} />
      <div className="df-side__veil" onClick={() => setOpen(false)} />

      <aside className="df-side">
        <Link href="/dashboard" className="df-side__brand" aria-label="DropFlow, tableau de bord">
          <Logo />
        </Link>
        <nav className="df-side__nav" aria-label="Menu principal">
          {groups.map((group) => (
            <div key={group.title ?? "home"} className="df-side__group">
              {group.title && <p className="df-side__title">{group.title}</p>}
              {group.items.map(({ href, label, icon: Icon, task }) => {
                const active = pathname === href || pathname.startsWith(`${href}/`);
                const count = pending.find((t) => t.key === task)?.count;
                return (
                  <Link key={href} href={href} className="df-nav" aria-current={active ? "page" : undefined} title={collapsed ? label : undefined}>
                    <Icon />
                    <span className="df-nav__label">{label}</span>
                    {count ? <span className="df-nav__count">{count > 99 ? "99+" : count}</span> : null}
                  </Link>
                );
              })}
            </div>
          ))}
        </nav>
      </aside>

      <div className="df-app__main">
        <header className="df-top">
          <button type="button" className="df-iconbtn" onClick={toggleMenu} aria-label={open ? "Fermer le menu" : "Ouvrir ou réduire le menu"}>
            {open ? <X className="lg:!hidden" /> : <Menu className="lg:!hidden" />}
            {collapsed ? <PanelLeftOpen className="!hidden lg:!block" /> : <PanelLeftClose className="!hidden lg:!block" />}
          </button>
          <nav className="df-crumbs" aria-label="Fil d'Ariane">
            {parent && (
              <>
                <Link href={parent.href} className="hidden sm:block">
                  {parent.label}
                </Link>
                <ChevronRight className="hidden sm:block" />
              </>
            )}
            <b>{current}</b>
          </nav>
          <div className="df-top__right">
            {balance !== null && (
              <Link href="/finance" className="df-top__money hidden sm:inline-flex" title="Votre solde disponible">
                <Wallet /> {money(balance)}
              </Link>
            )}
            <button type="button" className="df-iconbtn" onClick={() => setTheme(theme === "dark" ? "light" : "dark")} aria-label={theme === "dark" ? "Passer en mode clair" : "Passer en mode sombre"}>
              {theme === "dark" ? <Sun /> : <Moon />}
            </button>
            <Popover
              label={pending.length ? `${pending.length} ${pending.length > 1 ? "sujets" : "sujet"} à traiter` : "Rien à traiter"}
              className="df-iconbtn df-bell"
              button={
                <>
                  <Bell />
                  {pending.length > 0 && <span className="df-bell__dot" />}
                </>
              }
            >
              <p className="df-pop__title">À traiter</p>
              {pending.length === 0 ? (
                <p className="df-pop__row !cursor-default hover:!bg-transparent">
                  <CheckCircle2 style={{ color: "var(--df-aqua)" }} /> <span>Tout est à jour</span>
                </p>
              ) : (
                pending.map((task) => (
                  <Link key={task.key} href={task.href} className="df-pop__row">
                    <span>{task.label}</span>
                    <ChevronRight />
                  </Link>
                ))
              )}
            </Popover>
            <Popover label="Mon compte" className="df-avatar is--me" button={initials(user.name)}>
              <div className="flex items-center gap-3 p-3">
                <span className="df-avatar">{initials(user.name)}</span>
                <span className="min-w-0">
                  <span className="block font-bold truncate">{user.name}</span>
                  <span className="df-small block truncate">{roleLabel(user.roles)}</span>
                </span>
              </div>
              <hr className="df-hr my-1" />
              <Link href="/settings" className="df-pop__row">
                <Settings /> <span>Paramètres</span>
              </Link>
              <button type="button" className="df-pop__row" onClick={signOut}>
                <LogOut /> <span>Se déconnecter</span>
              </button>
            </Popover>
          </div>
        </header>
        <main key={pathname} className="df-app__page df-pagein">
          <CatalogAccess.Provider value={canProducts.read(user.roles)}>
            <TasksContext.Provider value={tasks}>{children}</TasksContext.Provider>
          </CatalogAccess.Provider>
        </main>
      </div>
      <Toast toast={news && { kind: "info", text: news.label }} onClose={clearNews} />
    </div>
  );
}
