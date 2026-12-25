const ID = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";

/** Everything the screens use. The backend's test hook, payment webhook and documentation stay out of reach. */
const ALLOWED = [
  "GET restaurants",
  "GET restaurants/:id",
  "GET restaurants/:id/menu",
  "POST restaurants/:id/menu",
  "DELETE restaurants/:id/menu/:id",
  "GET orders",
  "POST orders",
  "GET orders/:id/details",
  "POST orders/:id/status",
  "GET orders/:id/track",
  "POST payments/mock/:id",
  "POST riders/:id/location",
  "GET riders/:id/offers",
  "GET riders/:id/offers/:id",
  "POST riders/:id/offers/:id/accept",
  "POST riders/:id/offers/:id/reject",
  "POST support/ask",
  "GET support/delays",
  "GET admin/overview",
  "GET admin/riders",
].map((rule) => new RegExp(`^${rule.replaceAll(":id", ID)}$`));

export function isAllowed(method: string, path: string[]): boolean {
  const request = `${method} ${path.join("/")}`;
  return !request.includes("\n") && ALLOWED.some((rule) => rule.test(request));
}
