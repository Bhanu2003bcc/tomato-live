import Link from "next/link";

export function Brand() {
  return (
    <Link href="/" className="flex min-h-14 items-center gap-2 text-lg font-bold tracking-tight">
      <svg viewBox="0 0 32 32" aria-hidden className="size-7">
        <circle cx="16" cy="19" r="12" className="fill-tomato" />
        <path d="M16 12C13 5 7 5 4 7c4 0 5 3 8 4-3 0-5 2-6 5 4-1 7-3 10-3s6 2 10 3c-1-3-3-5-6-5 3-1 4-4 8-4-3-2-9-2-12 5Z" className="fill-leaf" />
      </svg>
      Tomato Live
    </Link>
  );
}
