import AuthFrame from "@/components/welcome/AuthFrame";
import RegisterForm from "@/components/welcome/RegisterForm";

export const metadata = { title: "Créer un compte" };

export default async function RegisterPage({ searchParams }: { searchParams: Promise<{ type?: string }> }) {
  const { type } = await searchParams;
  return (
    <AuthFrame>
      <RegisterForm initialRole={type === "fournisseur" ? "SUPPLIER" : "MERCHANT"} />
    </AuthFrame>
  );
}
