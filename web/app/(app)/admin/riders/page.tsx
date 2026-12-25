import type { Metadata } from "next";
import { AdminRiders } from "@/components/admin-riders";

export const metadata: Metadata = { title: "Riders" };

export default function AdminRidersPage() {
  return <AdminRiders />;
}
