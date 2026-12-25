import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, it, vi } from "vitest";
import { api } from "@/lib/api";
import { fakeServer, ID, show } from "@/test/screen";
import { MenuEditor } from "./menu-editor";

vi.mock("@/lib/api", async (original) => ({ ...(await original<object>()), api: vi.fn() }));

it("adds a dish and is ready for the next one", async () => {
  const items: object[] = [];
  fakeServer(api, { [`restaurants/${ID}/menu`]: () => ({ items: [...items] }) });
  show(<MenuEditor />, "RESTAURANT");
  expect(await screen.findByText("Your menu is empty. Add your first dish above.")).toBeInTheDocument();

  await userEvent.type(screen.getByLabelText("Dish"), "Masala Dosa");
  await userEvent.type(screen.getByLabelText("Price in ₹"), "120.50");
  items.push({ id: "dosa", name: "Masala Dosa", price: 120.5 });
  await userEvent.click(screen.getByRole("button", { name: "Add dish" }));

  expect(api).toHaveBeenCalledWith(`restaurants/${ID}/menu`, { body: { name: "Masala Dosa", price: 120.5 } });
  expect(await screen.findByText("₹120.50")).toBeInTheDocument();
  expect(screen.getByLabelText("Dish")).toHaveValue("");
  expect(screen.getByLabelText("Dish")).toHaveFocus();
});

it("removes a dish after asking", async () => {
  let items = [{ id: "dosa", name: "Masala Dosa", price: 120 }];
  fakeServer(api, {
    [`restaurants/${ID}/menu/dosa`]: () => { items = []; },
    [`restaurants/${ID}/menu`]: () => ({ items }),
  });
  show(<MenuEditor />, "RESTAURANT");
  await userEvent.click(await screen.findByRole("button", { name: "Remove Masala Dosa" }));
  await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Yes, remove it" }));
  expect(api).toHaveBeenCalledWith(`restaurants/${ID}/menu/dosa`, { method: "DELETE" });
  expect(await screen.findByText("Your menu is empty. Add your first dish above.")).toBeInTheDocument();
});
