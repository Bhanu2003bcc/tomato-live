import AxeBuilder from "@axe-core/playwright";
import { expect, type Page, test } from "@playwright/test";
import { act, join, near, order, signInAsAdmin, somewhere } from "./people";

/** Checks contrast, names, roles and structure, on a computer and on a phone, where nothing may be cut off either. */
async function check(page: Page, path: string, ready: string | RegExp) {
  await page.goto(path);
  await expect(page.getByText(ready).filter({ visible: true }).first()).toBeVisible();
  for (const width of [1280, 360]) {
    await page.setViewportSize({ width, height: 800 });
    // The attribution on the map keeps the look its licence asks for.
    const { violations } = await new AxeBuilder({ page }).exclude(".leaflet-control-attribution").analyze();
    const found = violations.map(({ id, nodes }) => `${id}: ${nodes.map((node) => node.html).join(" ")}`);
    expect.soft(found, `${path} at ${width}px`).toEqual([]);
    const tooWide = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect.soft(tooWide, `${path} at ${width}px`).toBeLessThanOrEqual(0);
  }
}

test("public pages", async ({ page }) => {
  await check(page, "/", "How an order travels");
  await check(page, "/sign-in", "New here?");
  await check(page, "/sign-up?role=RESTAURANT", "Move the map until the pin is on your restaurant.");
  await check(page, "/credits", "Photo credits");
  await check(page, "/nowhere", "This page does not exist");
});

test("pages of everyone taking part in an order", async ({ browser }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Spice Kitchen", spot);
  const rider = await join(browser, "RIDER", "Ravi", near(spot));
  const customer = await join(browser, "CUSTOMER", "Asha", near(spot, 0.01));
  const [unpaid, paid] = await Promise.all([order(customer, kitchen, near(spot), { paid: false }), order(customer, kitchen, near(spot))]);

  await check(customer.page, "/restaurants", "Deliver to");
  await check(customer.page, `/restaurants/${kitchen.id}`, "Paneer Wrap");
  await check(customer.page, `/orders/${unpaid}`, "This is a demo. No real money is taken.");
  await check(customer.page, "/orders", "2 × Paneer Wrap");
  await check(kitchen.page, "/kitchen", "Accept");
  await check(kitchen.page, "/kitchen/menu", "Paneer Wrap");

  await act(rider, `riders/${rider.id}/location`, near(spot));
  await act(kitchen, `orders/${paid}/status`, { status: "ACCEPTED" });
  await act(kitchen, `orders/${paid}/status`, { status: "READY" });
  await rider.page.goto("/deliveries");
  await rider.page.getByRole("switch").click();
  await check(rider.page, "/deliveries", /s left$/);
  await rider.page.getByRole("button", { name: "Accept" }).click();
  await check(rider.page, "/deliveries", "Pick up at Spice Kitchen");
  await check(customer.page, `/orders/${paid}`, "Ravi is going to the restaurant");
});

test("admin pages", async ({ browser, page }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Spice Kitchen", spot);
  const customer = await join(browser, "CUSTOMER", "Asha", spot);
  const rider = await join(browser, "RIDER", "Ravi", spot);
  await act(rider, `riders/${rider.id}/location`, spot);
  const id = await order(customer, kitchen, spot);

  await signInAsAdmin(page);
  await check(page, "/admin", "Orders placed");
  await check(page, "/admin/orders?status=PLACED", "Spice Kitchen");
  await check(page, `/admin/orders/${id}`, "History");
  await check(page, "/admin/riders", "Open offers");
  await check(page, "/admin/delays", /late order|No late orders/);
});
