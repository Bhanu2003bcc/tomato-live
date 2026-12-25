import type { Metadata } from "next";
import { OrderPage } from "@/components/order-page";

export const metadata: Metadata = { title: "Your order" };

export default async function CustomerOrderPage({ params }: PageProps<"/orders/[id]">) {
  return <OrderPage id={(await params).id} />;
}
