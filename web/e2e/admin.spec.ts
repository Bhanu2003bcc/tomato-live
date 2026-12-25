import { expect, test } from "@playwright/test";
import { act, join, near, order, signInAsAdmin, somewhere } from "./people";

test("bars are as long as their numbers say, on wide and narrow screens", async ({ browser, page }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", "Kitchen", spot);
  const customer = await join(browser, "CUSTOMER", "Asha", spot);
  for (let i = 0; i < 3; i++) await order(customer, kitchen, spot, { paid: false });
  await act(customer, `orders/${await order(customer, kitchen, spot, { paid: false })}/status`, { status: "CANCELLED" });

  await signInAsAdmin(page);
  for (const width of [1280, 360]) {
    await page.setViewportSize({ width, height: 800 });
    await page.waitForTimeout(700); // The bars grow to their length.
    const bars = await page.getByRole("list", { name: "Orders by step" }).getByRole("link").evaluateAll((links) =>
      links.map((link) => {
        const [bar, number] = link.lastElementChild!.children;
        return { value: Number(number!.textContent), length: bar!.getBoundingClientRect().width };
      }),
    );
    const longest = bars.reduce((a, b) => (b.value > a.value ? b : a));
    expect(longest.length).toBeGreaterThan(100);
    for (const { value, length } of bars) expect(length / longest.length).toBeCloseTo(value / longest.value, 1);
  }
});

test("an admin sees the numbers, finds an order and cancels it", async ({ browser, page }) => {
  const spot = somewhere();
  const kitchen = await join(browser, "RESTAURANT", `Kitchen ${crypto.randomUUID().slice(0, 8)}`, spot);
  const customer = await join(browser, "CUSTOMER", "Asha", near(spot));
  const rider = await join(browser, "RIDER", `Ravi ${crypto.randomUUID().slice(0, 8)}`, somewhere());
  await act(rider, `riders/${rider.id}/location`, somewhere());
  const id = await order(customer, kitchen, near(spot));

  await signInAsAdmin(page);
  await expect(page.getByRole("link", { name: "Orders placed" })).toBeVisible();
  await page.getByRole("list", { name: "Orders by step" }).getByRole("link", { name: /^Placed/ }).click();
  await expect(page).toHaveURL("/admin/orders?status=PLACED");
  await page.getByRole("link", { name: kitchen.name }).click();
  await expect(page).toHaveURL(`/admin/orders/${id}`);
  await expect(page.getByRole("region", { name: "People and payment" })).toContainText("PaymentPaid");

  await customer.page.goto(`/orders/${id}`);
  await page.getByRole("button", { name: "Cancel order" }).click();
  await page.getByRole("button", { name: "Yes, cancel it" }).click();
  await expect(page.getByRole("region", { name: "Progress" })).toContainText("Cancelled");
  // The customer sees it at once, and that the money comes back.
  await expect(customer.page.getByRole("heading", { level: 1 })).toHaveText("This order was cancelled");
  await expect(customer.page.getByText("Your payment was returned.")).toBeVisible();

  await page.getByRole("link", { name: "Riders" }).click();
  await expect(page.getByRole("row", { name: rider.name })).toContainText("Online");
  await page.getByRole("link", { name: "Delays" }).click();
  await page.getByText("Last 7 days").click();
  await expect(page.getByRole("radio", { name: "Last 7 days" })).toBeChecked();
});
