import type { NextRequest } from "next/server";
import { openSession } from "@/lib/backend";

export const maxDuration = 300;

export const POST = (request: NextRequest) => openSession(request, "/api/auth/register");
