"use client";

import { useEffect } from "react";
import { api, useSlowServer } from "@/lib/api";

/** Says what went wrong. Screen readers announce it at once. */
export function ErrorNotice({ children }: { children: React.ReactNode }) {
  return children ? (
    <p role="alert" className="rounded-control bg-tomato-soft px-3 py-2 text-tomato-deep">
      {children}
    </p>
  ) : null;
}

export function SlowServerNotice() {
  const slow = useSlowServer();
  return (
    <div role="status" className="sticky top-0 z-[1100]">
      {slow && (
        <p className="bg-ink px-4 py-2 text-center text-sm font-medium text-white">
          The free server was asleep and is starting. This can take up to two minutes.
        </p>
      )}
    </div>
  );
}

/** Starts the sleeping server while people are still reading or typing. */
export function WakeServer() {
  useEffect(() => {
    api("wake").catch(() => {});
  }, []);
  return null;
}
