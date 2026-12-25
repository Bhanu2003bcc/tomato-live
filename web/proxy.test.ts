import { NextRequest } from "next/server";
import { describe, expect, it } from "vitest";
import { tokenFor } from "@/test/tokens";
import { config, proxy } from "./proxy";

const visit = (path: string, token?: string) =>
  proxy(new NextRequest(`https://app.example${path}`, { headers: token ? { cookie: `__Host-session=${token}` } : {} }));
const target = (response: Response) => response.headers.get("location")?.replace("https://app.example", "");

describe("who may open a page", () => {
  it("sends visitors without a session to the sign-in page and remembers where they wanted to go", () => {
    expect(target(visit("/orders/123?a=b"))).toBe("/sign-in?next=%2Forders%2F123%3Fa%3Db");
  });

  it("sends people away from pages of another role", () => {
    expect(target(visit("/admin", tokenFor("CUSTOMER")))).toBe("/restaurants");
    expect(target(visit("/kitchen/menu", tokenFor("RIDER")))).toBe("/deliveries");
  });

  it("opens a role's own pages", () => {
    expect(target(visit("/admin/riders", tokenFor("ADMIN")))).toBeUndefined();
  });

  it("skips the public pages for people who are signed in", () => {
    for (const page of ["/", "/sign-in", "/sign-up"]) {
      expect(target(visit(page, tokenFor("RESTAURANT")))).toBe("/kitchen");
      expect(target(visit(page))).toBeUndefined();
    }
  });
});

describe("where the guard runs", () => {
  const guarded = (path: string) => new RegExp(`^${config.matcher}$`).test(path);

  it("covers every page, whatever its address looks like", () => {
    for (const page of ["/", "/orders/a.b", "/admin", "/apiary", "/foodie", "/credits"]) expect(guarded(page)).toBe(true);
  });

  it("leaves the API and built files alone", () => {
    for (const file of ["/api/orders", "/_next/static/chunk.js", "/icon.svg", "/food/pizza.webp", "/food/small/pizza.webp", "/hero.webp", "/hero-small.webp"]) expect(guarded(file)).toBe(false);
  });
});

describe("content security policy", () => {
  const policy = (response: Response) => response.headers.get("content-security-policy")!;

  it("allows only our own scripts, with a new secret on every visit", () => {
    const [first, second] = [policy(visit("/sign-in")), policy(visit("/sign-in"))];

    expect(first).toMatch(/script-src 'self' 'nonce-[\w+/=]{20,}' 'strict-dynamic'/);
    expect(first).not.toContain("unsafe");
    expect(first).not.toBe(second);
    for (const rule of ["default-src 'self'", "object-src 'none'", "base-uri 'none'", "frame-ancestors 'none'", "form-action 'self'"]) {
      expect(first).toContain(rule);
    }
  });

  it("is passed to the page, which needs the secret for its own scripts", () => {
    const response = visit("/sign-in");

    expect(response.headers.get("x-middleware-request-content-security-policy")).toBe(policy(response));
  });
});
