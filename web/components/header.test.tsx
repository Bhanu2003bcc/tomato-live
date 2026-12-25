import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { leaveTo } from "@/lib/leave";
import { Header } from "./header";

let path = "/admin/orders";
vi.mock("next/navigation", () => ({ usePathname: () => path }));
vi.mock("@/lib/leave", () => ({ leaveTo: vi.fn() }));
vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

beforeEach(() => localStorage.clear());
const links = () =>
  within(screen.getByRole("navigation")).getAllByRole("link").map((link) => link.textContent);

it("shows the pages of a role and marks the open one", () => {
  render(<Header role="ADMIN" />);
  expect(links()).toEqual(["Overview", "Orders", "Riders", "Delays"]);
  expect(screen.getByRole("link", { name: "Orders" })).toHaveAttribute("aria-current", "page");
  expect(screen.getByRole("link", { name: "Overview" })).not.toHaveAttribute("aria-current");
});

it("marks the list while one of its entries is open", () => {
  path = "/orders/123";
  render(<Header role="CUSTOMER" />);
  expect(links()).toEqual(["Restaurants", "Orders"]);
  expect(screen.getByRole("link", { name: "Orders" })).toHaveAttribute("aria-current", "page");
});

it("signs out and forgets what this browser remembered", async () => {
  localStorage.setItem("tomato.place", "{}");
  render(<Header role="CUSTOMER" />);
  await userEvent.click(screen.getByRole("button", { name: "Sign out" }));
  expect(api).toHaveBeenCalledWith("session", { method: "DELETE" });
  expect(localStorage.length).toBe(0);
  expect(leaveTo).toHaveBeenCalledWith("/");
});
