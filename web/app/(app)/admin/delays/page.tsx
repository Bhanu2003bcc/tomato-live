import type { Metadata } from "next";
import { AdminDelays } from "@/components/admin-delays";

export const metadata: Metadata = { title: "Delays" };

export default function AdminDelaysPage() {
  return <AdminDelays />;
}
