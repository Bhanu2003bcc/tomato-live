import { Brand } from "./brand";
import { FoodPhoto } from "./food-photo";
import { WakeServer } from "./notice";

/** The frame around signing in and creating an account. */
export function EntryPage({ title, children, other }: { title: string; children: React.ReactNode; other: React.ReactNode }) {
  return (
    <div className="min-h-dvh bg-surface lg:grid lg:grid-cols-2">
      <div className="mx-auto w-full max-w-lg px-4 pb-12 sm:px-6">
        <WakeServer />
        <header><Brand /></header>
        <main className="mt-8 lg:mt-16">
          <h1 className="mb-6 sm:text-4xl">{title}</h1>
          {children}
          <p className="mt-6 border-t border-line pt-4 text-muted">{other}</p>
        </main>
      </div>
      <FoodPhoto src="/hero.webp" className="sticky top-0 hidden h-dvh w-full object-[30%_50%] lg:block" />
    </div>
  );
}
