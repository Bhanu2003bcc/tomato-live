import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, it, vi } from "vitest";
import { api, ApiError } from "@/lib/api";
import type { Order } from "@/lib/types";
import { fakeServer, ID, order, show } from "@/test/screen";
import { KitchenBoard } from "./kitchen-board";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

let orders: Order[];
function open(list: Order[], answers: Record<string, unknown> = {}, dishes: unknown[] = [{ id: "1" }]) {
  orders = list;
  fakeServer(api, {
    orders: () => ({ orders, next: null }),
    [`restaurants/${ID}/menu`]: { items: dishes },
    ...answers,
  });
  show(<KitchenBoard />, "RESTAURANT");
}
const column = (name: RegExp) => screen.findByRole("region", { name });

it("sorts orders into the steps of the kitchen", async () => {
  open([
    order({ id: "a", customer_name: "Asha" }),
    order({ id: "b", customer_name: "Bela", status: "ACCEPTED" }),
    order({ id: "c", customer_name: "Chris", status: "READY" }),
    order({ id: "d", customer_name: "Dina", status: "READY", rider_name: "Ravi" }),
    order({ id: "e", customer_name: "Emil", status: "PICKED_UP", rider_name: "Ravi" }),
  ]);
  expect(await column(/New/)).toHaveTextContent("Asha");
  expect(await column(/Cooking/)).toHaveTextContent("Bela");
  const ready = await column(/Ready/);
  expect(within(ready).getByText("Chris").closest("li")).toHaveTextContent("Looking for a rider");
  expect(within(ready).getByText("Dina").closest("li")).toHaveTextContent("Ravi will pick this up");
  expect(await column(/On the way/)).toHaveTextContent("Emil");
  expect(document.title).toBe("(1) Kitchen · Tomato Live");
});

it("asks for the orders under way only", async () => {
  open([]);
  await column(/New/);
  expect(api).toHaveBeenCalledWith("orders?status=PLACED,ACCEPTED,READY,PICKED_UP&limit=100");
});

it("does not ask the kitchen to act on unpaid orders", async () => {
  open([order({ payment_status: "PENDING" })]);
  expect(await screen.findByText("1 more order is waiting for its payment.")).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: /Accept/ })).toBeNull();
});

it("accepts an order, and later marks the food as ready", async () => {
  const id = order().id;
  open([order()], { [`orders/${id}/status`]: () => { orders = [order({ status: "ACCEPTED" })]; } });
  await userEvent.click(await screen.findByRole("button", { name: "Accept order of Asha" }));
  expect(api).toHaveBeenCalledWith(`orders/${id}/status`, { body: { status: "ACCEPTED" } });
  await userEvent.click(await screen.findByRole("button", { name: "Food is ready for Asha" }));
  expect(api).toHaveBeenCalledWith(`orders/${id}/status`, { body: { status: "READY" } });
});

it("explains a refusal and shows the order's new state", async () => {
  open([order()], {
    [`orders/${order().id}/status`]: () => { orders = []; return new ApiError(409, "ILLEGAL_TRANSITION", "The order was cancelled"); },
  });
  await userEvent.click(await screen.findByRole("button", { name: "Accept order of Asha" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("The order was cancelled");
  await waitFor(() => expect(screen.queryByText("Asha")).toBeNull());
});

it("asks before cancelling", async () => {
  open([order({ status: "ACCEPTED" })], { [`orders/${order().id}/status`]: () => { orders = []; } });
  await userEvent.click(await screen.findByRole("button", { name: "Cancel order of Asha" }));
  await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Yes, cancel it" }));
  expect(api).toHaveBeenCalledWith(`orders/${order().id}/status`, { body: { status: "CANCELLED" } });
});

it("tells a new restaurant to add dishes, because customers cannot find it before", async () => {
  open([], {}, []);
  expect(await screen.findByText(/Customers can find you as soon as your menu has a dish/)).toBeInTheDocument();
  expect(screen.getByRole("link", { name: "Add your first dish" })).toHaveAttribute("href", "/kitchen/menu");
});
