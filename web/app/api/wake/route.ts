import { type NextRequest, NextResponse } from "next/server";
import { forward } from "@/lib/backend";

export const maxDuration = 300;

/** The free server sleeps when nobody uses it. The sign-in page calls this, so it wakes up while people type. */
export async function GET(request: NextRequest) {
  const answer = await forward(request, "/actuator/health");
  await answer.body?.cancel();
  return NextResponse.json({ awake: answer.ok }, { headers: { "cache-control": "no-store" } });
}
