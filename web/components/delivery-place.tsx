"use client";

import { useState } from "react";
import { useStored } from "@/lib/stored";
import type { Place } from "@/lib/types";
import { PlacePicker } from "./place-picker";

export const useDeliveryPlace = () => useStored<Place | null>("tomato.place", null);

/** Where the food should go. The map loads only when it is opened. */
export function DeliveryPlace({ open: startOpen = false }: { open?: boolean }) {
  const [place, setPlace] = useDeliveryPlace();
  const [open, setOpen] = useState(startOpen);
  return (
    <div className="grid gap-3">
      <div className="flex min-h-11 flex-wrap items-center justify-between gap-2">
        <p>
          <span className="font-semibold">Deliver to</span>{" "}
          <span className="text-muted">{place ? "your saved place" : "no place set yet"}</span>
        </p>
        <button type="button" aria-expanded={open} className="link min-h-11" onClick={() => setOpen(!open)}>
          {open ? "Close map" : place ? "Change place" : "Set place"}
        </button>
      </div>
      {open && <PlacePicker value={place} onChange={setPlace} hint="Move the map until the pin is on your door." />}
    </div>
  );
}
