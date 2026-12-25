import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, ID, show } from "@/test/screen";
import { OrderBuilder } from "./order-builder";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push }) }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("./place-picker", () => ({
  PlacePicker: ({ onChange }: { onChange: (place: object) => void }) => (
    <button type="button" onClick={() => onChange({ lat: 12.9, lng: 77.6 })}>Pick a place</button>
  ),
}));

const menu = { items: [{ id: "wrap", name: "Paneer Wrap", price: 150.1 }, { id: "soup", name: "Soup", price: 80.2 }] };
const server = (order: unknown = { id: "new-order" }) =>
  fakeServer(api, { [`restaurants/${ID}/menu`]: menu, [`restaurants/${ID}`]: { id: ID, name: "Spice Kitchen" }, orders: order });
const sent = () => vi.mocked(api).mock.calls.filter(([path]) => path === "orders").map(([, options]) => options!);
const add = (dish: string) => userEvent.click(screen.getByRole("button", { name: `Add one ${dish}` }));
const send = () => userEvent.click(screen.getByRole("button", { name: /^Place order/ }));

beforeEach(() => {
  localStorage.clear();
  push.mockReset();
});

it("collects dishes, shows the exact total and places the order", async () => {
  server();
  show(<OrderBuilder id={ID} />);
  expect(await screen.findByRole("heading", { level: 1, name: "Spice Kitchen" })).toBeInTheDocument();
  await screen.findByText("Soup");
  expect(screen.getByText("Your basket is empty. Add a dish to start.")).toBeInTheDocument();

  await add("Paneer Wrap");
  await add("Paneer Wrap");
  await add("Soup");
  await add("Soup");
  await userEvent.click(screen.getByRole("button", { name: "Remove one Soup" }));
  await userEvent.click(screen.getByRole("button", { name: "Pick a place" }));
  expect(within(screen.getByRole("region", { name: "Your order" })).getByText("₹380.40")).toBeInTheDocument();

  await send();
  expect(sent()).toEqual([{
    key: expect.stringMatching(/^[0-9a-f-]{36}$/),
    body: {
      restaurant_id: ID,
      items: [{ menu_item_id: "wrap", quantity: 2 }, { menu_item_id: "soup", quantity: 1 }],
      delivery_location: { lat: 12.9, lng: 77.6 },
    },
  }]);
  expect(push).toHaveBeenCalledWith("/orders/new-order");
  expect(localStorage.getItem(`tomato.basket.${ID}`)).toBe("{}");
});

it("asks for the place before ordering", async () => {
  server();
  show(<OrderBuilder id={ID} />);
  await screen.findByText("Soup");
  await add("Soup");
  await send();
  expect(await screen.findByRole("alert")).toHaveTextContent("Show on the map where the food should go");
  expect(sent()).toHaveLength(0);
});

it("repeats a failed order with the same key, so it cannot be placed twice, and a changed one with a new key", async () => {
  server(new Error("No connection"));
  show(<OrderBuilder id={ID} />);
  await screen.findByText("Soup");
  await add("Soup");
  await userEvent.click(screen.getByRole("button", { name: "Pick a place" }));
  await send();
  expect(await screen.findByRole("alert")).toHaveTextContent("No connection");
  await send();
  await add("Soup");
  await send();

  const keys = sent().map((options) => options.key);
  expect(keys).toHaveLength(3);
  expect(keys[1]).toBe(keys[0]);
  expect(keys[2]).not.toBe(keys[0]);
});

it("keeps the basket on this device, but drops dishes that left the menu", async () => {
  localStorage.setItem(`tomato.basket.${ID}`, '{"soup":2,"gone":1}');
  server();
  show(<OrderBuilder id={ID} />);
  await waitFor(() => expect(screen.getByRole("button", { name: /^Place order/ })).toHaveTextContent("₹160.40"));
});
