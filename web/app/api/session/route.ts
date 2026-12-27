import { type NextRequest, NextResponse } from "next/server";
import { API, closeSession, openSession, refuseOtherSites } from "@/lib/backend";

export const maxDuration = 300;

export const POST = (request: NextRequest) => openSession(request, `${API}/auth/login`);

export async function DELETE(request: NextRequest) {
  return refuseOtherSites(request) ?? closeSession(new NextResponse(null, { status: 204 }));
}
