import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { Footer } from "@/components/footer";
import { Header } from "@/components/header";
import { Session } from "@/components/session";
import { readSession, SESSION_COOKIE } from "@/lib/session";

export default async function AppLayout({ children }: { children: React.ReactNode }) {
  const session = readSession((await cookies()).get(SESSION_COOKIE)?.value);
  if (!session) redirect("/sign-in");
  return (
    <Session person={{ id: session.id, role: session.role }}>
      <a href="#main" className="button sr-only focus:not-sr-only focus:absolute focus:z-[1200]">Skip to content</a>
      {/* Customers get a white page, so that the photos stand out. */}
      <div className={`flex min-h-dvh flex-col ${session.role === "CUSTOMER" ? "bg-surface" : ""}`}>
        <Header role={session.role} />
        <main id="main" className="mx-auto w-full max-w-6xl flex-1 px-4 py-6 sm:px-6 sm:py-8">{children}</main>
        {session.role === "CUSTOMER" && <Footer />}
      </div>
    </Session>
  );
}
