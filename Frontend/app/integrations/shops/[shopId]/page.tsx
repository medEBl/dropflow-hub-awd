import ShopDetail from "@/components/m2/ShopDetail";

export const metadata = { title: "Boutique | Intégrations DropFlow Hub" };

export default async function ShopPage({ params }: { params: Promise<{ shopId: string }> }) {
  const { shopId } = await params;
  return <ShopDetail shopId={shopId} />;
}
