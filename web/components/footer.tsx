import Link from "next/link";

export function Footer() {
  return (
    <footer className="border-t border-line">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-x-6 px-4 py-4 text-sm text-muted sm:px-6">
        <p>Photos show examples of a dish, not the restaurant&apos;s own plate.</p>
        <Link href="/credits" className="inline-flex min-h-11 items-center underline underline-offset-4 hover:text-ink">Photo credits</Link>
      </div>
    </footer>
  );
}
