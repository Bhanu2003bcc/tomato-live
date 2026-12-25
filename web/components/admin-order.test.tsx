import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { useTracking } from "@/lib/tracking";
import type { Order } from "@/lib/types";
import { fakeServer, order, show } from "@/test/screen";
import { AdminOrder } from "./admin-order";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("@/lib/tracking", () => ({ useTracking: vi.fn() }));
vi.mock("./map", () => ({ PlacesMap: ({ pins }: { pins: { name: string }[] }) => <p>Map: {pins.map((pin) => pin.name).join(", ")}</p> }));

const id = order().id;
let current: Order;
beforeEach(() => {
  vi.mocked(useTracking).mockReturnValue({ live: true, location: null, eta: null });
});
function open(changes: Partial<Order>) {
  current = order(changes);
  fakeServer(api, { [`orders/${id}/details`]: () => current, [`orders/${id}/status`]: () => { current = order({ status: "CANCELLED" }); } });
  show(<AdminOrder id={id} />, "ADMIN");
}

it("shows who is involved and when each step happened", async () => {
  open({
    status: "READY", rider_name: "Ravi",
    history: [
      { status: "PLACED", changed_at: "2026-12-25T10:00:00Z" },
      { status: "ACCEPTED", changed_at: "2026-12-25T10:05:00Z" },
      { status: "READY", changed_at: "2026-12-25T10:25:00Z" },
    ],
  });
  expect(await screen.findByRole("heading", { level: 1 })).toHaveTextContent("Order from Spice Kitchen");
  const people = screen.getByRole("region", { name: "People and payment" });
  expect(people).toHaveTextContent("CustomerAsha");
  expect(people).toHaveTextContent("RiderRavi");
  expect(people).toHaveTextContent("PaymentPaid");
  const steps = within(screen.getByRole("list", { name: "History" })).getAllByRole("listitem");
  expect(steps).toHaveLength(3);
  expect(steps[2]).toHaveTextContent("Ready");
  expect(steps[2]).toHaveTextContent("after 20 min");
  expect(screen.getByText("Map: Spice Kitchen, Asha")).toBeInTheDocument();
});

it("cancels an order until a rider has the food", async () => {
  open({ status: "READY" });
  await userEvent.click(await screen.findByRole("button", { name: "Cancel order" }));
  await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Yes, cancel it" }));
  expect(api).toHaveBeenCalledWith(`orders/${id}/status`, { body: { status: "CANCELLED" } });
  expect(await screen.findByText("Cancelled", { selector: "span" })).toBeInTheDocument();
});

it("offers no way back once the food is on the road", async () => {
  open({ status: "PICKED_UP", rider_name: "Ravi" });
  await screen.findByRole("heading", { level: 1 });
  expect(screen.queryByRole("button", { name: "Cancel order" })).toBeNull();
});
