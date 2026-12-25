import { expect, test } from "@playwright/test";
import { act, join, near, somewhere } from "./people";

test("a customer finds a restaurant, orders, pays and follows the delivery", async ({ browser }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", `Kitchen ${crypto.randomUUID().slice(0, 8)}`, spot);
  const rider = await join(browser, "RIDER", "Ravi", near(spot));
  const { page } = await join(browser, "CUSTOMER", "Asha", near(spot, 0.01));

  await page.goto("/restaurants");
  await page.getByRole("button", { name: "Set place" }).click();
  await page.getByRole("button", { name: "Use my position" }).click();
  await expect(page.getByText("Place set. Move the map to change it.")).toBeVisible();
  await page.getByRole("searchbox").fill(kitchen.name);
  await page.getByRole("link", { name: kitchen.name }).click();

  await expect(page.getByRole("heading", { level: 1 })).toHaveText(kitchen.name);
  await page.getByRole("button", { name: "Add one Paneer Wrap" }).click();
  await page.getByRole("button", { name: "Add one Paneer Wrap" }).click();
  await page.reload();
  // The saved basket and place are back, so there is nothing left to ask.
  await expect(page.getByRole("button", { name: "Change place" })).toBeVisible();
  await expect(page.getByRole("application")).toBeHidden();
  await page.getByRole("button", { name: "Place order (₹300.00)" }).click();

  const headline = page.getByRole("heading", { level: 1 });
  await expect(headline).toHaveText(`Pay to send your order to ${kitchen.name}`);
  const id = page.url().split("/").at(-1)!;
  await page.getByRole("button", { name: "Pay ₹300.00" }).click();
  await expect(headline).toHaveText(`Waiting for ${kitchen.name} to accept`);

  await act(kitchen, `orders/${id}/status`, { status: "ACCEPTED" });
  await expect(headline).toHaveText(`${kitchen.name} is cooking`);
  await page.getByRole("button", { name: "Where is my order?" }).click();
  await expect(page.getByText("Automatic answer from your order's data")).toBeVisible();

  await act(rider, `riders/${rider.id}/location`, near(spot));
  await act(kitchen, `orders/${id}/status`, { status: "READY" });
  let offer: string | undefined;
  await expect.poll(async () => {
    offer = (await (await rider.request.get(`/api/riders/${rider.id}/offers`)).json()).offers[0]?.offer_id;
    return offer;
  }).toBeTruthy();
  await act(rider, `riders/${rider.id}/offers/${offer}/accept`);
  await expect(headline).toHaveText("Ravi is going to the restaurant");
  await expect(page.getByText(/^About \d+ min|^About less than a minute/)).toBeVisible();
  await expect(page.locator(".pin-rider")).toHaveText("Ravi");
  expect((await page.locator(".pin-rider span").boundingBox())!.height).toBeGreaterThan(20);

  await act(rider, `orders/${id}/status`, { status: "PICKED_UP" });
  await expect(headline).toHaveText("Ravi is bringing your food");
  await act(rider, `orders/${id}/status`, { status: "DELIVERED" });
  await expect(headline).toHaveText("Delivered. Enjoy your meal");

  await page.getByRole("link", { name: "All orders" }).click();
  await expect(page.getByRole("link", { name: kitchen.name })).toContainText("Delivered");
});

test("a customer can cancel until the restaurant accepts, and is asked first", async ({ browser }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Kitchen", spot);
  const customer = await join(browser, "CUSTOMER", "Asha", spot);
  const { page } = customer;
  const menu = await (await customer.request.get(`/api/restaurants/${kitchen.id}/menu`)).json();
  const answer = await customer.request.post("/api/orders", {
    data: { restaurant_id: kitchen.id, items: [{ menu_item_id: menu.items[0].id, quantity: 1 }], delivery_location: spot },
    headers: { origin: "http://localhost:3000", "idempotency-key": crypto.randomUUID() },
  });
  await page.goto(`/orders/${(await answer.json()).id}`);

  await page.getByRole("button", { name: "Cancel order" }).click();
  await page.getByRole("button", { name: "Keep the order" }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  await page.getByRole("button", { name: "Cancel order" }).click();
  await page.getByRole("button", { name: "Yes, cancel it" }).click();
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("This order was cancelled");
});
