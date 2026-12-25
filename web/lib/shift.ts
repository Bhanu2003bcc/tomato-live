import { useEffect, useRef, useState } from "react";
import { api, messageOf } from "./api";
import type { Place } from "./types";

type Shift = {
  online: boolean;
  /** A position set on the map, used instead of the device's. */
  byHand: Place | null;
  /** True during a delivery, when a customer follows the rider. */
  busy: boolean;
};

/** The server takes riders offline after 60 seconds of silence, so these leave room for a few lost messages. */
const BUSY_MS = 5_000;
const IDLE_MS = 15_000;

/** Reports where the rider is for as long as they are online and the page is open. */
export function useShift(riderId: string, { online, byHand, busy }: Shift) {
  const [device, setDevice] = useState<Place | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const useDevice = online && byHand === null;
  const place = byHand ?? device;

  useEffect(() => {
    if (!useDevice) return;
    const watch = navigator.geolocation.watchPosition(
      ({ coords }) => setDevice({ lat: Number(coords.latitude.toFixed(5)), lng: Number(coords.longitude.toFixed(5)) }),
      () => setProblem("Your position is not available. Allow it in the browser, or set it on the map below."),
      { enableHighAccuracy: true },
    );
    return () => navigator.geolocation.clearWatch(watch);
  }, [useDevice]);

  const newest = useRef(place);
  useEffect(() => {
    newest.current = place;
  });
  const ready = online && place !== null;

  useEffect(() => {
    if (!ready) return;
    let sending = false;
    async function send() {
      if (sending) return;
      sending = true;
      try {
        await api(`riders/${riderId}/location`, { body: newest.current });
        setProblem(null);
      } catch (error) {
        setProblem(`Your position was not sent. ${messageOf(error)}`);
      }
      sending = false;
    }
    void send();
    const timer = setInterval(send, busy ? BUSY_MS : IDLE_MS);
    return () => clearInterval(timer);
  }, [ready, busy, riderId]);

  return { place, problem: online ? problem : null };
}
