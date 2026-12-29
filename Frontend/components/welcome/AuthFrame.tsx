import FlowLines from "./FlowLines";
import OrderStory from "./OrderStory";
import WelcomeBar from "./WelcomeBar";

/** Pages de compte : le formulaire à gauche, l'histoire d'une commande à droite. Même mise en page que la connexion. */
export default function AuthFrame({ children }: { children: React.ReactNode }) {
  return (
    <div className="df-auth">
      <div className="df-auth__side">
        <WelcomeBar />
        <main className="df-auth__form">{children}</main>
      </div>
      <aside className="df-auth__show" aria-hidden>
        <FlowLines />
        <OrderStory />
      </aside>
    </div>
  );
}
