"use client";

import { useMemo } from "react";
import type { Tracking } from "@/lib/tracking";
import type { Order } from "@/lib/types";
import { type Pin, PlacesMap } from "./map";

/** @param home the name at the customer's place */
export function LiveMap({ order, tracking: { location }, home }: { order: Order; tracking: Tracking; home: string }) {
  const { restaurant, delivery_location, rider_name } = order;
  const pins = useMemo(() => {
    const places: Pin[] = [{ place: restaurant.location, name: restaurant.name }, { place: delivery_location, name: home }];
    if (location) places.push({ place: location, name: rider_name ?? "Rider", rider: true });
    return places;
  }, [restaurant, delivery_location, rider_name, location, home]);
  return <PlacesMap pins={pins} label="Map of the restaurant, the customer's place and the rider" />;
}
