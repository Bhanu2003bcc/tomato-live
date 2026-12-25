export type Place = { lat: number; lng: number };

export const STEPS = ["PLACED", "ACCEPTED", "READY", "PICKED_UP", "DELIVERED"] as const;
export type OrderStatus = (typeof STEPS)[number] | "CANCELLED";
export const isFinished = (status: OrderStatus) => status === "DELIVERED" || status === "CANCELLED";
export type PaymentStatus = "PENDING" | "SUCCEEDED" | "FAILED" | "REFUNDED";

export type Restaurant = { id: string; name: string; location: Place };
export type RestaurantEntry = Restaurant & {
  distance_meters: number | null;
  /** Some of the menu, first what was searched for. */
  dishes?: string[];
  price_from?: number;
};
export type Dish = { id: string; name: string; price: number };

export type Order = {
  id: string;
  status: OrderStatus;
  payment_status: PaymentStatus;
  total: number;
  items: { name: string; quantity: number; unit_price: number }[];
  restaurant: Restaurant;
  customer_name: string;
  rider_name: string | null;
  delivery_location: Place;
  history: { status: OrderStatus; changed_at: string }[];
  created_at: string;
};
export type OrderPage = { orders: Order[]; next: string | null };
