import "./globals.css";
import type { Metadata, Viewport } from "next";
import localFont from "next/font/local";
import { connection } from "next/server";
import { SlowServerNotice } from "@/components/notice";

const main = localFont({ src: "./fonts/figtree-latin-wght-normal.woff2", weight: "300 900", variable: "--font-main" });
// Holds the rupee sign. The browser loads it only for text that needs it.
const extra = localFont({
  src: "./fonts/figtree-latin-ext-wght-normal.woff2",
  weight: "300 900",
  variable: "--font-extra",
  preload: false,
  adjustFontFallback: false,
  declarations: [{ prop: "unicode-range", value: "U+0100-02BA, U+1E00-1E9F, U+20A0-20AB, U+20AD-20C0" }],
});

export const metadata: Metadata = {
  title: { default: "Tomato Live", template: "%s · Tomato Live" },
  description: "Order food from restaurants near you and follow the rider live on the map.",
};
export const viewport: Viewport = { themeColor: "#ffffff" };

export default async function RootLayout({ children }: { children: React.ReactNode }) {
  // Every page is written on request, because its scripts carry a secret that changes on every visit (see proxy.ts).
  await connection();
  return (
    <html lang="en" className={`${main.variable} ${extra.variable}`}>
      <body className="min-h-dvh">
        <SlowServerNotice />
        {children}
      </body>
    </html>
  );
}
