import type { Metadata } from "next";
import { OrderList } from "@/components/order-list";

export const metadata: Metadata = { title: "Past deliveries" };

export default function PastDeliveriesPage() {
  return (
    <div className="grid gap-5">
      <h1>Past deliveries</h1>
      <OrderList empty="Finished deliveries appear here." statuses={["DELIVERED", "CANCELLED"]} by="restaurant" />
    </div>
  );
}
