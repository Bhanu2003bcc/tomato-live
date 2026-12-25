"use client";

import { useMemo } from "react";
import useSWR from "swr";
import { messageOf } from "@/lib/api";
import { time } from "@/lib/format";
import type { Place } from "@/lib/types";
import { PlacesMap } from "./map";
import { ErrorNotice } from "./notice";
import { Empty, LoadError, Loading } from "./states";

type Rider = {
  id: string;
  name: string;
  online: boolean;
  last_seen_at: string;
  location: Place;
  active: number;
  reserved: number;
  capacity: number;
};

const RELOAD_MS = 10_000;

export function AdminRiders() {
  const { data, error, mutate } = useSWR<{ riders: Rider[] }>("admin/riders", { refreshInterval: RELOAD_MS });
  const riders = data?.riders;
  const pins = useMemo(() => (riders ?? []).map(({ location, name, online }) => ({ place: location, name, rider: online })), [riders]);
  if (!riders) return error ? <LoadError error={error} retry={mutate} /> : <Loading />;

  return (
    <div className="grid gap-5">
      <h1>Riders</h1>
      <ErrorNotice>{error && `This list may be old. ${messageOf(error)}`}</ErrorNotice>
      {riders.length === 0 ? (
        <Empty>No rider has been online in the last 10 minutes.</Empty>
      ) : (
        <>
          <PlacesMap pins={pins} label="Map of the riders" />
          <div className="card py-0 sm:py-0">
            <table className="table">
              <thead>
                <tr><th scope="col">Name</th><th scope="col">State</th><th scope="col">Deliveries</th><th scope="col">Open offers</th></tr>
              </thead>
              <tbody>
                {riders.map((rider) => (
                  <tr key={rider.id}>
                    <th scope="row" className="break-words">{rider.name}</th>
                    <td>
                      <span className={`inline-block rounded-control px-2 py-1 text-sm font-semibold ${rider.online ? "bg-leaf-soft text-leaf" : "bg-canvas text-muted"}`}>
                        {rider.online ? "Online" : "Silent"}
                      </span>
                      {!rider.online && <span className="text-sm text-muted"> since {time(rider.last_seen_at)}</span>}
                    </td>
                    <td className="number">{rider.active} of {rider.capacity}</td>
                    <td className="number">{rider.reserved}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  );
}
