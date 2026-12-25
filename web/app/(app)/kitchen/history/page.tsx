import type { Metadata } from "next";
import { OrderList } from "@/components/order-list";

export const metadata: Metadata = { title: "Past orders" };

export default function PastOrdersPage() {
  return (
    <div className="grid gap-5">
      <h1>Past orders</h1>
      <OrderList empty="Finished orders appear here." statuses={["DELIVERED", "CANCELLED"]} by="customer" />
    </div>
  );
}
