import type { Metadata } from "next";
import { RestaurantList } from "@/components/restaurant-list";

export const metadata: Metadata = { title: "Restaurants" };

export default function RestaurantsPage() {
  return <RestaurantList />;
}
