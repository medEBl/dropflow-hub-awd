import UsersClient from "@/components/account/UsersClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Utilisateurs" };

export default async function Page() {
  return <UsersClient user={await currentUser()} />;
}
