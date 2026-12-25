import type { Metadata } from "next";
import Link from "next/link";
import { EntryPage } from "@/components/entry-page";
import { SignInForm } from "@/components/sign-in-form";

export const metadata: Metadata = { title: "Sign in" };

export default async function SignInPage({ searchParams }: PageProps<"/sign-in">) {
  const { next } = await searchParams;
  return (
    <EntryPage title="Sign in" other={<>New here? <Link href="/sign-up" className="link">Create an account</Link></>}>
      <SignInForm next={typeof next === "string" ? next : undefined} />
    </EntryPage>
  );
}
