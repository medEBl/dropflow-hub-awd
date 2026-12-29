import ShopsClient from "@/components/m2/ShopsClient";
import { currentUser } from "@/lib/server/user";

export const metadata = { title: "Boutiques" };

export default async function Page() {
  return <ShopsClient user={await currentUser()} />;
}
