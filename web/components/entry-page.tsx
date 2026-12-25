import { Brand } from "./brand";
import { WakeServer } from "./notice";

/** The frame around signing in and creating an account. */
export function EntryPage({ title, children, other }: { title: string; children: React.ReactNode; other: React.ReactNode }) {
  return (
    <div className="mx-auto max-w-lg px-4 pb-12 sm:px-6">
      <WakeServer />
      <header><Brand /></header>
      <main className="card mt-4 sm:p-8">
        <h1 className="mb-6">{title}</h1>
        {children}
        <p className="mt-6 border-t border-line pt-4 text-muted">{other}</p>
      </main>
    </div>
  );
}
