import { isRole, type Role } from "./pages";

/** `__Host-` makes browsers insist on HTTPS and on this exact host. */
export const SESSION_COOKIE = "__Host-session";

export type Session = { id: string; role: Role; expiresAt: number };

/**
 * Reads who is signed in, without checking the signature: the key stays on the backend, which checks every request.
 * So this may choose which page to show, but never what someone is allowed to do.
 */
export function readSession(token: string | undefined): Session | null {
  try {
    const claims = JSON.parse(Buffer.from(token!.split(".")[1]!, "base64url").toString());
    const expiresAt = claims.exp * 1000;
    return isRole(claims.role) && typeof claims.sub === "string" && expiresAt > Date.now()
      ? { id: claims.sub, role: claims.role, expiresAt }
      : null;
  } catch {
    return null;
  }
}
