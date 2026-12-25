import type { Metadata } from "next";
import { Brand } from "@/components/brand";
import { FoodPhoto } from "@/components/food-photo";
import credits from "@/lib/photo-credits.json";
import { photoUrl } from "@/lib/photos";

export const metadata: Metadata = { title: "Photo credits" };

export default function CreditsPage() {
  return (
    <div className="mx-auto max-w-6xl px-4 pb-16 sm:px-6">
      <header><Brand /></header>
      <main className="mt-4">
        <h1>Photo credits</h1>
        <p className="mt-2 max-w-prose text-muted">
          These photos come from Wikimedia Commons. We cropped them, made them smaller and saved them as WebP. The changed
          photos keep the licence named beside each one.
        </p>
        <ul className="mt-8 grid grid-cols-1 gap-x-8 gap-y-5 sm:grid-cols-2 lg:grid-cols-3">
          {credits.map(({ photo, title, author, license, license_url, source }) => (
            <li key={photo} className="flex items-start gap-3">
              <FoodPhoto small src={photoUrl(photo)} className="h-14 w-18 shrink-0 rounded-control" />
              <p className="min-w-0 text-sm break-words">
                <a href={source} className="link">{title}</a>
                <span className="block text-muted">
                  {author}, {license_url ? <a href={license_url} rel="license" className="underline underline-offset-2">{license}</a> : license}
                </span>
              </p>
            </li>
          ))}
        </ul>
      </main>
    </div>
  );
}
