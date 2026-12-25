import { type NextRequest, NextResponse } from "next/server";
import { homeFor, roleForPage } from "@/lib/pages";
import { readSession, SESSION_COOKIE } from "@/lib/session";

const PUBLIC_PAGES = ["/", "/sign-in", "/sign-up"];

/** Runs before every page: opens it, or sends the visitor to the right one. */
export function proxy(request: NextRequest) {
  const { pathname, search } = request.nextUrl;
  const session = readSession(request.cookies.get(SESSION_COOKIE)?.value);
  const needed = roleForPage(pathname);

  if (session && (PUBLIC_PAGES.includes(pathname) || (needed && needed !== session.role))) {
    return NextResponse.redirect(new URL(homeFor(session.role), request.url));
  }
  if (!session && needed) {
    const signIn = new URL("/sign-in", request.url);
    signIn.searchParams.set("next", pathname + search);
    return NextResponse.redirect(signIn);
  }

  // Next.js reads the nonce from the request's policy and adds it to the scripts it writes into the page.
  const policy = contentSecurityPolicy(crypto.randomUUID().replaceAll("-", ""));
  const headers = new Headers(request.headers);
  headers.set("content-security-policy", policy);
  const response = NextResponse.next({ request: { headers } });
  response.headers.set("content-security-policy", policy);
  return response;
}

function contentSecurityPolicy(nonce: string) {
  const development = process.env.NODE_ENV === "development";
  return [
    "default-src 'self'",
    `script-src 'self' 'nonce-${nonce}' 'strict-dynamic'${development ? " 'unsafe-eval'" : ""}`,
    `style-src 'self' ${development ? "'unsafe-inline'" : `'nonce-${nonce}'`}`,
    "img-src 'self' data: https://tile.openstreetmap.org",
    "object-src 'none'",
    "base-uri 'none'",
    "form-action 'self'",
    "frame-ancestors 'none'",
  ].join("; ");
}

// Every page. The API checks sessions itself, and the rest are plain files.
export const config = { matcher: "/((?!api/|_next/|food/|hero.webp|hero-small.webp|icon.svg|robots.txt).*)" };
