/** An unsigned token with the claims the backend puts into real ones. */
export function tokenFor(role: string, { id = "3fa85f64-5717-4562-b3fc-2c963f66afa6", expiresIn = 3600 } = {}) {
  const part = (value: object) => Buffer.from(JSON.stringify(value)).toString("base64url");
  const exp = Math.floor(Date.now() / 1000) + expiresIn;
  return `${part({ alg: "HS256" })}.${part({ sub: id, role, exp })}.signature`;
}
