import type { Metadata } from "next";
import { OrderList } from "@/components/order-list";

export const metadata: Metadata = { title: "Your orders" };

export default function OrdersPage() {
  return (
    <div className="grid gap-5">
      <h1>Your orders</h1>
      <OrderList empty="You have not ordered anything yet. Choose a restaurant to start." linkTo="/orders" />
    </div>
  );
}
