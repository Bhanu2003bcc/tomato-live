import { expect, test } from "@playwright/test";
import { act, join, near, order, somewhere } from "./people";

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

test("a customer finds restaurants by a dish, with photos, and comes back to the same search", async ({ browser }) => {
  const kitchen = await join(browser, "RESTAURANT", "Kitchen", somewhere());
  const dish = `Pizza ${crypto.randomUUID().slice(0, 8)}`;
  await act(kitchen, `restaurants/${kitchen.id}/menu`, { name: dish, price: 240 });
  const { page } = await join(browser, "CUSTOMER", "Asha", somewhere());

  // A link from the start page carries the search along.
  await page.goto(`/restaurants?q=${encodeURIComponent(dish)}`);
  const card = page.getByRole("link", { name: "Kitchen" });
  await expect(card).toContainText("From ₹150");
  const photo = card.locator("img");
  await expect(photo).toHaveAttribute("src", "/food/pizza.webp");
  await expect.poll(() => photo.evaluate((image: HTMLImageElement) => image.naturalWidth)).toBe(640);

  await card.click();
  await expect(page.getByRole("region", { name: "Menu" }).getByText(dish)).toBeVisible();
  await page.goBack();
  await expect(page.getByRole("searchbox")).toHaveValue(dish);

  // The list to come back to is the last one looked at, not the first.
  await page.getByRole("searchbox").fill("Paneer Wrap");
  await expect(page).toHaveURL("/restaurants?q=Paneer+Wrap");
  await page.getByRole("link", { name: "Kitchen" }).first().click();
  await expect(page.getByRole("region", { name: "Menu" })).toBeVisible();
  await page.goBack();
  await expect(page.getByRole("searchbox")).toHaveValue("Paneer Wrap");
  await page.getByRole("navigation").getByRole("link", { name: "Restaurants" }).click();
  await expect(page.getByRole("searchbox")).toHaveValue("");
  await page.getByRole("button", { name: "Burger" }).click();
  await expect(page).toHaveURL("/restaurants?q=Burger");
  await expect(page.getByRole("heading", { name: "Places for “Burger”" })).toBeVisible();
});

test("lists and menus keep their place while they load on a phone", async ({ browser }) => {
  const kitchen = await join(browser, "RESTAURANT", "Saffron Courtyard Kitchen, Connaught Place", somewhere());
  for (const name of ["Masala Dosa", "Pizza", "Dal Makhani", "Biryani"]) await act(kitchen, `restaurants/${kitchen.id}/menu`, { name, price: 90 });
  const { page } = await join(browser, "CUSTOMER", "Asha", somewhere());
  await page.setViewportSize({ width: 390, height: 844 });
  await page.route(/restaurants/, async (route) => {
    if (route.request().resourceType() === "fetch") await new Promise((answer) => setTimeout(answer, route.request().url().endsWith("/menu") ? 400 : 800));
    await route.continue();
  });
  for (const [path, ready] of [["/restaurants", /₹/], [`/restaurants/${kitchen.id}`, "Dal Makhani"]] as const) {
    await page.goto(path);
    await expect(page.getByText(ready).first()).toBeVisible();
    await expect(page.getByRole("heading", { level: 1 })).not.toHaveText("Menu");
    const moved = await page.evaluate(() => new Promise<number>((resolve) => {
      new PerformanceObserver((list) => resolve(list.getEntries().reduce((sum, entry) => sum + (entry as PerformanceEntry & { value: number }).value, 0))).observe({ type: "layout-shift", buffered: true });
      setTimeout(() => resolve(0), 500);
    }));
    // Google calls anything up to 0.1 good.
    expect.soft(moved, path).toBeLessThan(0.05);
  }
});

test("a customer can cancel until the restaurant accepts, and is asked first", async ({ browser }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Kitchen", spot);
  const customer = await join(browser, "CUSTOMER", "Asha", spot);
  const { page } = customer;
  await page.goto(`/orders/${await order(customer, kitchen, spot, { paid: false })}`);

  await page.getByRole("button", { name: "Cancel order" }).click();
  await page.getByRole("button", { name: "Keep the order" }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  await page.getByRole("button", { name: "Cancel order" }).click();
  await page.getByRole("button", { name: "Yes, cancel it" }).click();
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("This order was cancelled");
});
