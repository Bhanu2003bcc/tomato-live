import Link from "next/link";
import { Brand } from "@/components/brand";
import { Journey } from "@/components/journey";
import { WakeServer } from "@/components/notice";

export default function Home() {
  return (
    <div className="mx-auto max-w-6xl px-4 sm:px-6">
      <WakeServer />
      <header className="flex items-center justify-between gap-4">
        <Brand />
        <Link href="/sign-in" className="inline-flex min-h-11 items-center font-semibold hover:text-tomato">Sign in</Link>
      </header>
      <main className="grid items-center gap-10 py-10 lg:min-h-[calc(100dvh-7rem)] lg:grid-cols-2 lg:gap-16">
        <div>
          <h1 className="text-4xl sm:text-5xl">Order food and watch it come to your door</h1>
          <p className="mt-4 max-w-prose text-lg text-muted">
            Customers, restaurants and riders share one order. When someone moves it forward, everyone sees it at once.
          </p>
          <div className="mt-8 flex flex-wrap gap-3">
            <Link href="/sign-up" className="button">Order food</Link>
            <Link href="/sign-up?role=RESTAURANT" className="button button-quiet">Run a restaurant</Link>
            <Link href="/sign-up?role=RIDER" className="button button-quiet">Deliver</Link>
          </div>
        </div>
        <section aria-labelledby="journey">
          <h2 id="journey" className="mb-3">How an order travels</h2>
          <Journey />
        </section>
      </main>
    </div>
  );
}
