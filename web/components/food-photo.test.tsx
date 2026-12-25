import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, ID, order, show } from "@/test/screen";
import { FoodPhoto } from "./food-photo";
import { MenuEditor } from "./menu-editor";
import { OrderBuilder } from "./order-builder";
import { OrderList } from "./order-list";

vi.mock("next/navigation", () => ({ useRouter: () => ({ push: vi.fn() }) }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));
vi.mock("./place-picker", () => ({ PlacePicker: () => null }));

const menu = { items: [{ id: "dosa", name: "Masala Dosa", price: 120 }, { id: "own", name: "Chef's surprise", price: 80 }] };
const photosIn = (element: HTMLElement) => [...element.querySelectorAll("img")].map((image) => image.getAttribute("src"));

beforeEach(() => localStorage.clear());

it("shows each dish with its photo, and an empty plate when no photo fits", async () => {
  fakeServer(api, { [`restaurants/${ID}/menu`]: menu, [`restaurants/${ID}`]: { id: ID, name: "Spice Kitchen" } });
  show(<OrderBuilder id={ID} />);
  const [dosa, own] = within(await screen.findByRole("region", { name: "Menu" })).getAllByRole("listitem");
  expect(photosIn(dosa!)).toEqual(["/food/small/masala-dosa.webp"]);
  expect(photosIn(own!)).toEqual([]);
});

it("keeps the basket within reach on phones", async () => {
  fakeServer(api, { [`restaurants/${ID}/menu`]: menu, [`restaurants/${ID}`]: { id: ID, name: "Spice Kitchen" } });
  show(<OrderBuilder id={ID} />);
  await screen.findByRole("button", { name: "Add one Masala Dosa" });
  expect(screen.queryByRole("link", { name: /View your order/ })).toBeNull();
  await userEvent.click(screen.getByRole("button", { name: "Add one Masala Dosa" }));
  await userEvent.click(screen.getByRole("button", { name: "Add one Masala Dosa" }));
  await userEvent.click(screen.getByRole("button", { name: "Add one Chef's surprise" }));
  const bar = screen.getByRole("link", { name: /View your order/ });
  expect(bar).toHaveAttribute("href", "#basket");
  expect(bar).toHaveTextContent("3 dishes");
  expect(bar).toHaveTextContent("₹320.00");
});

it("shows photos in lists of orders and in the restaurant's own menu", async () => {
  fakeServer(api, { orders: { orders: [order()], next: null }, [`restaurants/${ID}/menu`]: menu });
  const { unmount } = show(<OrderList empty="" linkTo="/orders" />);
  expect(photosIn((await screen.findAllByRole("listitem"))[0]!)).toHaveLength(1);
  unmount();
  show(<MenuEditor />, "RESTAURANT");
  expect(photosIn((await screen.findAllByRole("listitem"))[0]!)).toEqual(["/food/small/masala-dosa.webp"]);
});

it("leaves photos out of what screen readers say, because the dish's name stands beside them", () => {
  render(<FoodPhoto src="/food/pizza.webp" />);
  expect(screen.queryByRole("img")).toBeNull();
});
