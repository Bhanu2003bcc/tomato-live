import type { NextRequest } from "next/server";
import { API, openSession } from "@/lib/backend";

export const maxDuration = 300;

export const POST = (request: NextRequest) => openSession(request, `${API}/auth/register`);
