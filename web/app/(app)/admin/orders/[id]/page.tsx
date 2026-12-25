import type { Metadata } from "next";
import { AdminOrder } from "@/components/admin-order";

export const metadata: Metadata = { title: "Order" };

export default async function AdminOrderPage({ params }: PageProps<"/admin/orders/[id]">) {
  return <AdminOrder id={(await params).id} />;
}
