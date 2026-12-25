import { render } from "@testing-library/react";
import type { ReactNode } from "react";
import { SWRConfig } from "swr";
import { vi } from "vitest";
import { Session } from "@/components/session";
import type { api as realApi } from "@/lib/api";
import type { Role } from "@/lib/pages";
import type { Order } from "@/lib/types";

export const ID = "3fa85f64-5717-4562-b3fc-2c963f66afa6";

/** Stands in for the server. Answers by path; a function decides anew on every call. */
export function fakeServer(api: typeof realApi, answers: Record<string, unknown>) {
  vi.mocked(api).mockReset();
  vi.mocked(api).mockImplementation(async (path) => {
    const key = Object.keys(answers).find((start) => path === start || path.startsWith(`${start}?`));
    if (!key) throw new Error(`Unexpected request: ${path}`);
    const answer = answers[key];
    const value = typeof answer === "function" ? answer(path) : answer;
    if (value instanceof Error) throw value;
    return value as never;
  });
}

export const show = (page: ReactNode, role: Role = "CUSTOMER") =>
  render(
    <SWRConfig value={{ provider: () => new Map(), dedupingInterval: 0 }}>
      <Session person={{ id: ID, role }}>{page}</Session>
    </SWRConfig>,
  );

export const order = (changes: Partial<Order> = {}): Order => ({
  id: "0c2f8a51-aaaa-4bbb-8ccc-1234567890ab",
  status: "PLACED",
  payment_status: "SUCCEEDED",
  total: 380,
  items: [
    { name: "Paneer Wrap", quantity: 2, unit_price: 150 },
    { name: "Soup", quantity: 1, unit_price: 80 },
  ],
  restaurant: { id: ID, name: "Spice Kitchen", location: { lat: 12.9, lng: 77.6 } },
  customer_name: "Asha",
  rider_name: null,
  delivery_location: { lat: 12.95, lng: 77.62 },
  history: [{ status: "PLACED", changed_at: "2026-12-25T10:00:00Z" }],
  created_at: "2026-12-25T10:00:00Z",
  ...changes,
});
