"use client";

import { useEffect, useRef, useState } from "react";
import type { Place } from "@/lib/types";
import { useMap } from "./map";
import { ErrorNotice } from "./notice";

/** Where the map starts for someone who has not chosen a place before: New Delhi. */
const START: Place = { lat: 28.6139, lng: 77.209 };

type Props = { value: Place | null; onChange: (place: Place) => void; hint: string };

/** The pin stays in the middle and the map moves under it, by hand, by arrow keys or to the device's position. */
export function PlacePicker({ value, onChange, hint }: Props) {
  const box = useRef<HTMLDivElement>(null);
  const ready = useMap(box, value ?? START, value ? 16 : 12);
  const [searching, setSearching] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const change = useRef(onChange);
  useEffect(() => {
    change.current = onChange;
  });

  useEffect(() => {
    if (!ready) return;
    const { map } = ready;
    const moved = () => {
      const { lat, lng } = map.getCenter().wrap();
      // Five decimals are about one metre.
      change.current({ lat: Number(lat.toFixed(5)), lng: Number(lng.toFixed(5)) });
    };
    map.on("moveend", moved);
    return () => void map.off("moveend", moved);
  }, [ready]);

  function locate() {
    setSearching(true);
    setError(null);
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setSearching(false);
        ready?.map.setView([coords.latitude, coords.longitude], 17, { animate: false });
      },
      () => {
        setSearching(false);
        setError("Your position is not available. Move the map instead.");
      },
      { enableHighAccuracy: true, timeout: 15_000 },
    );
  }

  return (
    <div className="grid gap-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p role="status" className="text-sm text-muted">
          {value ? "Place set. Move the map to change it." : hint}
        </p>
        <button type="button" className="button button-quiet" onClick={locate} disabled={!ready || searching}>
          {searching ? "Finding you…" : "Use my position"}
        </button>
      </div>
      <div className="relative isolate">
        <div ref={box} role="application" aria-label="Map. Use the arrow keys to move it under the pin." className="h-64 bg-line" />
        <svg viewBox="0 0 24 32" aria-hidden className="pointer-events-none absolute top-1/2 left-1/2 z-[1000] h-10 -translate-x-1/2 -translate-y-full">
          <path d="M12 31C5 21 2 16 2 11a10 10 0 0 1 20 0c0 5-3 10-10 20Z" className="fill-tomato stroke-white" strokeWidth="2" />
          <circle cx="12" cy="11" r="3.5" className="fill-white" />
        </svg>
      </div>
      <ErrorNotice>{error}</ErrorNotice>
    </div>
  );
}
