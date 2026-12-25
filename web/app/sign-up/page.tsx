import type { Metadata } from "next";
import Link from "next/link";
import { EntryPage } from "@/components/entry-page";
import { SignUpForm } from "@/components/sign-up-form";

export const metadata: Metadata = { title: "Create an account" };

export default async function SignUpPage({ searchParams }: PageProps<"/sign-up">) {
  const { role } = await searchParams;
  return (
    <EntryPage title="Create an account" other={<>Have an account? <Link href="/sign-in" className="link">Sign in</Link></>}>
      <SignUpForm role={role === "RESTAURANT" || role === "RIDER" ? role : "CUSTOMER"} />
    </EntryPage>
  );
}
