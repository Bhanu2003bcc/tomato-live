import type { Metadata } from "next";
import { RiderDesk } from "@/components/rider-desk";

export const metadata: Metadata = { title: "Deliveries" };

export default function DeliveriesPage() {
  return <RiderDesk />;
}
