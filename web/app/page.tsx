import Link from "next/link";
import { Brand } from "@/components/brand";
import { FoodPhoto } from "@/components/food-photo";
import { Footer } from "@/components/footer";
import { Journey } from "@/components/journey";
import { WakeServer } from "@/components/notice";
import { CRAVINGS, photoUrl } from "@/lib/photos";

const PARTNERS = [
  { role: "RESTAURANT", title: "Run a restaurant", text: "Put your dishes online and cook orders as soon as they are paid.", photo: "gujarati-cuisine" },
  { role: "RIDER", title: "Deliver", text: "Go online when it suits you and take the offers near you.", photo: "kathi-roll" },
];

export default function Home() {
  return (
    <div className="bg-surface">
      <WakeServer />
      <div className="relative isolate overflow-hidden bg-night text-white">
        <FoodPhoto src="/hero.webp" srcSet="/hero-small.webp 800w, /hero.webp 1280w" sizes="(min-width: 1024px) 56vw, 60vw" first className="absolute inset-0 -z-10 size-full bg-night object-[30%_40%] opacity-45 lg:left-auto lg:w-[56%] lg:opacity-100" />
        <div aria-hidden className="absolute inset-y-0 left-[44%] -z-10 hidden w-48 bg-linear-to-r from-night to-transparent lg:block" />
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <header className="flex items-center justify-between gap-4">
            <Brand />
            <Link href="/sign-in" className="inline-flex min-h-11 items-center font-semibold underline-offset-4 hover:underline">Sign in</Link>
          </header>
          <main className="max-w-xl py-20 sm:py-28 lg:max-w-md lg:py-36 xl:max-w-lg">
            <h1 className="text-5xl leading-[1.05] sm:text-6xl">Good food, on its way to you</h1>
            <p className="mt-5 text-lg text-white/90">Order from restaurants near you and watch the rider come to your door, live on the map.</p>
            <div className="mt-8 flex flex-wrap gap-3">
              <Link href="/sign-up" className="button min-h-13 px-7 text-lg">Order food</Link>
              <Link href="/sign-in" className="button min-h-13 border-white/60 bg-transparent px-6 text-lg hover:bg-white/10">I have an account</Link>
            </div>
          </main>
        </div>
      </div>

      <div className="mx-auto grid max-w-6xl gap-16 px-4 py-14 sm:px-6 sm:py-20">
        <section aria-labelledby="cravings">
          <h2 id="cravings" className="text-2xl font-bold sm:text-3xl">What are you craving?</h2>
          <ul className="mt-6 grid grid-cols-4 gap-x-3 gap-y-5 sm:grid-cols-7 sm:gap-x-4 [&>li:nth-child(n+13)]:max-sm:hidden">
            {CRAVINGS.map(({ word, photo }) => (
              <li key={word}>
                <Link href={`/restaurants?q=${word}`} className="group grid justify-items-center gap-2 text-sm font-medium sm:text-base hover:text-tomato">
                  <span className="w-full max-w-32 overflow-hidden rounded-full">
                    <FoodPhoto small src={photoUrl(photo)} className="aspect-square w-full transition duration-300 group-hover:scale-108" />
                  </span>
                  {word}
                </Link>
              </li>
            ))}
          </ul>
        </section>

        <section aria-labelledby="journey">
          <h2 id="journey" className="mb-6 text-2xl font-bold sm:text-3xl">How an order travels</h2>
          <Journey />
        </section>

        <section aria-labelledby="partners">
          <h2 id="partners" className="text-2xl font-bold sm:text-3xl">Work with us</h2>
          <ul className="mt-6 grid gap-6 md:grid-cols-2">
            {PARTNERS.map(({ role, title, text, photo }) => (
              <li key={role}>
                <Link href={`/sign-up?role=${role}`} className="group flex h-full items-stretch overflow-hidden rounded-2xl border border-line transition hover:shadow-soft">
                  <span className="grid flex-1 content-center gap-1 p-5 sm:p-6">
                    <span className="text-xl font-bold group-hover:text-tomato">{title}</span>
                    <span className="text-muted">{text}</span>
                  </span>
                  <FoodPhoto small src={photoUrl(photo)} className="min-h-36 w-2/5" />
                </Link>
              </li>
            ))}
          </ul>
        </section>
      </div>
      <Footer />
    </div>
  );
}
