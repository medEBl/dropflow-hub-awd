import Settings from "@/components/account/Settings";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Paramètres" };

export default async function Page() {
  return <Settings user={await currentUser()} />;
}
