/** Which pages belong to which role. The first one opens after signing in. */
const PAGES = {
  CUSTOMER: ["/restaurants", "/orders"],
  RESTAURANT: ["/kitchen"],
  RIDER: ["/deliveries"],
  ADMIN: ["/admin"],
} as const;

export type Role = keyof typeof PAGES;

export const homeFor = (role: Role): string => PAGES[role][0];

export function roleForPage(path: string): Role | null {
  const roles = Object.keys(PAGES) as Role[];
  return roles.find((role) => PAGES[role].some((page) => path === page || path.startsWith(`${page}/`))) ?? null;
}

export const isRole = (value: unknown): value is Role => typeof value === "string" && Object.hasOwn(PAGES, value);
