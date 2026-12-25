import { messageOf } from "@/lib/api";
import { ErrorNotice } from "./notice";

/** Grey shapes in place of content that is on its way. */
export function Loading({ rows = 3 }: { rows?: number }) {
  return (
    <div role="status" className="grid gap-3">
      <span className="sr-only">Loading</span>
      {Array.from({ length: rows }, (_, row) => (
        <div key={row} className="h-20 animate-pulse rounded-card bg-line" />
      ))}
    </div>
  );
}

export function LoadError({ error, retry }: { error: unknown; retry: () => unknown }) {
  return (
    <div className="grid justify-items-start gap-3">
      <ErrorNotice>{messageOf(error)}</ErrorNotice>
      <button type="button" className="button button-quiet" onClick={() => retry()}>Try again</button>
    </div>
  );
}

export function Empty({ children }: { children: React.ReactNode }) {
  return <p className="rounded-card border border-dashed border-edge px-4 py-10 text-center text-muted">{children}</p>;
}
