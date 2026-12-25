"use client";

import "leaflet/dist/leaflet.css";
import type * as Leaflet from "leaflet";
import { type RefObject, useEffect, useRef, useState } from "react";
import type { Place } from "@/lib/types";

type Ready = { L: typeof Leaflet; map: Leaflet.Map };

/** Loads the map code only when a map is shown. */
export function useMap(box: RefObject<HTMLDivElement | null>, start: Place, zoom: number): Ready | null {
  const [ready, setReady] = useState<Ready | null>(null);
  const first = useRef({ start, zoom });

  useEffect(() => {
    let map: Leaflet.Map | undefined;
    let gone = false;
    void import("leaflet").then(({ default: L }) => {
      if (gone || !box.current) return;
      map = L.map(box.current, { scrollWheelZoom: false }).setView(first.current.start, first.current.zoom);
      map.attributionControl.setPrefix(false);
      L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
        maxZoom: 19,
        attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
      }).addTo(map);
      setReady({ L, map });
    });
    return () => {
      gone = true;
      map?.remove();
    };
  }, [box]);
  return ready;
}

export type Pin = { place: Place; name: string; rider?: boolean };

/** Shows places by name. The view follows only when a pin appears or leaves the visible part. */
export function PlacesMap({ pins, label }: { pins: Pin[]; label: string }) {
  const box = useRef<HTMLDivElement>(null);
  const ready = useMap(box, pins[0]!.place, 14);
  const shown = useRef(0);

  useEffect(() => {
    if (!ready) return;
    const { L, map } = ready;
    const markers = pins.map(({ place, name, rider }) => {
      // Names come from other people, so they go in as text and never as HTML.
      const text = document.createElement("span");
      text.textContent = name;
      const icon = L.divIcon({ className: rider ? "pin pin-rider" : "pin", html: text, iconSize: [0, 0] });
      return L.marker(place, { icon, keyboard: false, zIndexOffset: rider ? 1000 : 0 }).addTo(map);
    });
    const bounds = L.latLngBounds(pins.map((pin) => pin.place));
    if (shown.current !== pins.length || !map.getBounds().contains(bounds)) {
      map.fitBounds(bounds, { padding: [56, 56], maxZoom: 16 });
      shown.current = pins.length;
    }
    return () => markers.forEach((marker) => marker.remove());
  }, [ready, pins]);

  return <div ref={box} role="region" aria-label={label} className="isolate h-72 bg-line sm:h-80" />;
}
