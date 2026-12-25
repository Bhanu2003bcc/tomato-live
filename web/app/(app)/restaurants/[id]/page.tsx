import type { Metadata } from "next";
import { OrderBuilder } from "@/components/order-builder";

export const metadata: Metadata = { title: "Menu" };

export default async function RestaurantPage({ params }: PageProps<"/restaurants/[id]">) {
  return <OrderBuilder id={(await params).id} />;
}
