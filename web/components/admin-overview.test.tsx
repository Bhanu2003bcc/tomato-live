import { screen, within } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, show } from "@/test/screen";
import { AdminOverview } from "./admin-overview";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

const overview = {
  since: "2026-12-24T10:00:00Z",
  orders: { PLACED: 4, ACCEPTED: 2, READY: 3, PICKED_UP: 1, DELIVERED: 30, CANCELLED: 0 },
  delivered_total: 8450,
  waiting_for_rider: 2,
  longest_wait_seconds: 130,
  riders_online: 12,
};
const tile = (name: string) => screen.getByText(name).closest("div")!;

it("shows the last day in numbers", async () => {
  fakeServer(api, { "admin/overview": overview });
  show(<AdminOverview />, "ADMIN");
  await screen.findByText("Orders placed");
  expect(tile("Orders placed")).toHaveTextContent("40");
  expect(tile("Delivered orders are worth")).toHaveTextContent("₹8,450.00");
  expect(tile("Riders online")).toHaveTextContent("12");
  expect(tile("Waiting for a rider")).toHaveTextContent("2");
  expect(tile("Waiting for a rider")).toHaveTextContent("The longest for 3 min");
});

it("shows where the orders are, each step leading to its orders", async () => {
  fakeServer(api, { "admin/overview": overview });
  show(<AdminOverview />, "ADMIN");
  const steps = within(await screen.findByRole("list", { name: "Orders by step" })).getAllByRole("link");
  expect(steps.map((step) => step.textContent)).toEqual([
    "Placed4", "Accepted2", "Ready3", "On the way1", "Delivered30", "Cancelled0",
  ]);
  expect(steps[2]).toHaveAttribute("href", "/admin/orders?status=READY");
});

it("stays useful when the riders cannot be counted, and calm when nobody waits", async () => {
  fakeServer(api, { "admin/overview": { ...overview, riders_online: null, waiting_for_rider: 0, longest_wait_seconds: 0 } });
  show(<AdminOverview />, "ADMIN");
  await screen.findByText("Orders placed");
  expect(tile("Riders online")).toHaveTextContent("Not known right now");
  expect(tile("Waiting for a rider")).toHaveTextContent("Every ready order has one");
});
