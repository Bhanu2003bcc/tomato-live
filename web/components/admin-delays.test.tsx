import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, show } from "@/test/screen";
import { AdminDelays } from "./admin-delays";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

const report = {
  since: "2026-12-24T10:00:00Z",
  late_orders: 3,
  by_category: { PICKUP_DELAY: 1, RIDER_UNAVAILABLE: 2 },
  orders: [
    { order_id: "o-1", status: "READY", category: "RIDER_UNAVAILABLE", slow_step: "RIDER_SEARCH", minutes_taken: 12, minutes_expected: 5 },
    { order_id: "o-2", status: "DELIVERED", category: "UNKNOWN", slow_step: null, minutes_taken: 80, minutes_expected: 60 },
  ],
};

it("names the reasons, the most frequent first, and leads to each late order", async () => {
  fakeServer(api, { "support/delays": report });
  show(<AdminDelays />, "ADMIN");
  const reasons = within(await screen.findByRole("list", { name: "Late orders by reason" })).getAllByRole("listitem");
  expect(reasons.map((reason) => reason.textContent)).toEqual(["No rider was free2", "Rider was slow to pick up1"]);

  const [, first, second] = within(screen.getByRole("table")).getAllByRole("row");
  expect(first).toHaveTextContent("Finding a rider");
  expect(first).toHaveTextContent("12 min");
  expect(first).toHaveTextContent("7 min");
  expect(within(first!).getByRole("link")).toHaveAttribute("href", "/admin/orders/o-1");
  expect(second).toHaveTextContent("The whole order");
});

it("looks further back on request", async () => {
  fakeServer(api, { "support/delays": { ...report, late_orders: 0, by_category: {}, orders: [] } });
  show(<AdminDelays />, "ADMIN");
  expect(await screen.findByText("No late orders in this time. Everything ran on time.")).toBeInTheDocument();
  expect(api).toHaveBeenCalledWith("support/delays?hours=24");
  await userEvent.click(screen.getByRole("radio", { name: "Last 7 days" }));
  expect(api).toHaveBeenCalledWith("support/delays?hours=168");
});
