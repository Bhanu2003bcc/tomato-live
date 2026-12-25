"use client";

export default function ErrorPage({ reset }: { error: Error; reset: () => void }) {
  return (
    <main className="card mx-auto my-8 max-w-lg">
      <h1>This page stopped working</h1>
      <p className="mt-2 mb-6 text-muted">Your orders are safe. Try again, or reload the page.</p>
      <button type="button" className="button" onClick={reset}>Try again</button>
    </main>
  );
}
