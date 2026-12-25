import Link from "next/link";
import { Brand } from "@/components/brand";

export default function NotFound() {
  return (
    <div className="mx-auto max-w-lg px-4 sm:px-6">
      <header><Brand /></header>
      <main className="card mt-4">
        <h1>This page does not exist</h1>
        <p className="mt-2 mb-6 text-muted">The address may be wrong, or the page has moved.</p>
        <Link href="/" className="button">Go to the start page</Link>
      </main>
    </div>
  );
}
