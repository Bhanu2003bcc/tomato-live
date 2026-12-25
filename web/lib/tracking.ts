import { useEffect, useRef, useState } from "react";
import { isFinished, type OrderStatus, type Place } from "./types";

export type Tracking = {
  /** False while the connection is interrupted. What is shown may then be old. */
  live: boolean;
  location: (Place & { recorded_at: string; stale: boolean }) | null;
  eta: { eta_seconds: number | null; unavailable_reason: string | null } | null;
};

const NOTHING: Tracking = { live: false, location: null, eta: null };
const FIRST_RETRY_MS = 2000;
const SLOWEST_RETRY_MS = 30_000;

/** Follows an order live. `onChange` is called when the order's details should be loaded again. */
export function useTracking(orderId: string, active: boolean, onChange: () => void): Tracking {
  const [tracking, setTracking] = useState(NOTHING);
  const changed = useRef(onChange);
  useEffect(() => {
    changed.current = onChange;
  });

  useEffect(() => {
    if (!active) return;
    let source: EventSource;
    let retry: ReturnType<typeof setTimeout> | undefined;
    let wait = FIRST_RETRY_MS;
    let riderSeen = false;

    function connect() {
      source = new EventSource(`/api/orders/${orderId}/track`);
      const on = <T>(name: string, receive: (data: T) => void) =>
        source.addEventListener(name, (event) => receive(JSON.parse((event as MessageEvent<string>).data)));

      on<{ status: OrderStatus } & Omit<Tracking, "live">>("snapshot", ({ status, location, eta }) => {
        wait = FIRST_RETRY_MS;
        riderSeen = location !== null;
        setTracking({ live: true, location, eta });
        statusChanged(status);
      });
      on<{ status: OrderStatus }>("status", ({ status }) => statusChanged(status));
      on<Tracking["location"]>("location", (location) => {
        setTracking((now) => ({ ...now, location }));
        if (!riderSeen) changed.current();
        riderSeen = true;
      });
      on<Tracking["eta"]>("eta", (eta) => setTracking((now) => ({ ...now, eta })));

      source.addEventListener("error", () => {
        setTracking((now) => ({ ...now, live: false }));
        // The browser reconnects after an interruption, but gives up when the server answers with an error.
        if (source.readyState === EventSource.CLOSED) {
          retry = setTimeout(connect, wait);
          wait = Math.min(wait * 2, SLOWEST_RETRY_MS);
        }
      });
    }

    function statusChanged(status: OrderStatus) {
      // The server ends the stream of a finished order. Without closing it here, the browser would ask again forever.
      if (isFinished(status)) source.close();
      changed.current();
    }

    connect();
    return () => {
      clearTimeout(retry);
      source.close();
    };
  }, [orderId, active]);
  return tracking;
}
