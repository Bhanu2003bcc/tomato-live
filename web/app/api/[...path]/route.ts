import { type NextRequest, NextResponse } from "next/server";
import { isAllowed } from "@/lib/allowed";
import { API, closeSession, forward, problem, refuseOtherSites } from "@/lib/backend";
import { readSession, SESSION_COOKIE } from "@/lib/session";

export const maxDuration = 300;

type Context = { params: Promise<{ path: string[] }> };

async function handle(request: NextRequest, { params }: Context) {
  const { path } = await params;
  if (!isAllowed(request.method, path)) return problem(404, "NOT_FOUND", "Not found");
  const refused = request.method === "GET" ? null : refuseOtherSites(request);
  if (refused) return refused;

  const token = request.cookies.get(SESSION_COOKIE)?.value;
  if (!readSession(token)) return closeSession(problem(401, "UNAUTHENTICATED", "Please sign in"));
  const answer = await forward(request, `${API}/${path.join("/")}${request.nextUrl.search}`, token);
  return answer.status === 401 ? closeSession(new NextResponse(answer.body, answer)) : answer;
}

export { handle as DELETE, handle as GET, handle as POST };
