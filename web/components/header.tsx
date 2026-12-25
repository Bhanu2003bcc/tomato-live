"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { api, useAction } from "@/lib/api";
import { leaveTo } from "@/lib/leave";
import type { Role } from "@/lib/pages";
import { Brand } from "./brand";
import { ErrorNotice } from "./notice";

const LINKS: Record<Role, [href: string, name: string][]> = {
  CUSTOMER: [["/restaurants", "Restaurants"], ["/orders", "Orders"]],
  RESTAURANT: [["/kitchen", "Kitchen"], ["/kitchen/menu", "Menu"], ["/kitchen/history", "Past orders"]],
  RIDER: [["/deliveries", "Deliveries"], ["/deliveries/history", "Past deliveries"]],
  ADMIN: [["/admin", "Overview"], ["/admin/orders", "Orders"], ["/admin/riders", "Riders"], ["/admin/delays", "Delays"]],
};

export function Header({ role }: { role: Role }) {
  const path = usePathname();
  const links = LINKS[role];
  // The longest address that fits, so an order's page belongs to "Orders" and not to "Overview".
  const open = links.filter(([href]) => path === href || path.startsWith(`${href}/`)).sort(([a], [b]) => b.length - a.length)[0];
  const { run, pending, error } = useAction(async () => {
    await api("session", { method: "DELETE" });
    localStorage.clear();
    sessionStorage.clear();
    leaveTo("/");
  });

  return (
    <header className="border-b border-line bg-surface">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 px-4 sm:px-6">
        <Brand />
        <button type="button" className="ml-auto min-h-11 text-sm font-semibold text-muted hover:text-ink sm:order-last" onClick={() => run()} disabled={pending}>
          Sign out
        </button>
        <nav aria-label="Main" className="-mx-2 flex w-full gap-1 sm:w-auto">
          {links.map((link) => (
            <Link
              key={link[0]}
              href={link[0]}
              aria-current={link === open ? "page" : undefined}
              className="flex min-h-11 items-center border-b-2 border-transparent px-2 font-medium whitespace-nowrap text-muted transition-colors hover:text-ink aria-[current]:border-tomato aria-[current]:text-ink sm:min-h-14"
            >
              {link[1]}
            </Link>
          ))}
        </nav>
      </div>
      <ErrorNotice>{error}</ErrorNotice>
    </header>
  );
}
