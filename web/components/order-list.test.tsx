import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, order, show } from "@/test/screen";
import { OrderList } from "./order-list";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

it("shows orders page by page, each leading to its own page", async () => {
  const [first, second] = [order({ id: "one" }), order({ id: "two", status: "DELIVERED" })];
  fakeServer(api, {
    orders: (path: string) => (path.includes("after=one") ? { orders: [second], next: null } : { orders: [first], next: "one" }),
  });
  show(<OrderList empty="Nothing yet" linkTo="/orders" />);

  const link = await screen.findByRole("link", { name: /Spice Kitchen/ });
  expect(link).toHaveAttribute("href", "/orders/one");
  expect(link).toHaveTextContent("2 × Paneer Wrap, 1 × Soup");
  await userEvent.click(screen.getByRole("button", { name: "Show older orders" }));
  expect(await screen.findAllByRole("link")).toHaveLength(2);
  expect(screen.queryByRole("button", { name: "Show older orders" })).toBeNull();
});

it("says what to expect when there is nothing", async () => {
  fakeServer(api, { orders: { orders: [], next: null } });
  show(<OrderList empty="Nothing yet" />);
  expect(await screen.findByText("Nothing yet")).toBeInTheDocument();
});

it("can show only some orders", async () => {
  fakeServer(api, { orders: { orders: [], next: null } });
  show(<OrderList empty="Nothing yet" statuses={["DELIVERED", "CANCELLED"]} />);
  await screen.findByText("Nothing yet");
  expect(api).toHaveBeenCalledWith("orders?limit=20&status=DELIVERED%2CCANCELLED");
});
