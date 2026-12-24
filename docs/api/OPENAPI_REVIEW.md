# API documentation review

Reviewed on 2026-12-24. The page is at `/docs`, and the machine-readable version at `/v3/api-docs`. `OpenApiTest` checks everything in the first table.

| The brief asks for | State |
|---|---|
| Available at `/docs` | Yes, without signing in |
| All required endpoints | Yes, all ten |
| JWT security scheme | Yes. Public endpoints are marked as such |
| Request and response examples | Yes, for every field |
| Error schema | Yes, with an example, on every endpoint |
| Role descriptions | Yes, in each summary. Order status has a table of who may make which step |
| Live tracking | Yes. Its four events are described, with a sample stream |

## Problems found and fixed

| Problem | Effect |
|---|---|
| No endpoint described its errors | A client developer could not see the error format |
| Request and response fields had no examples | Only the type of each value was shown |
| Five endpoints had no summary | Their purpose had to be guessed |
| Behind an HTTPS proxy, the page gave an `http://` address | "Try it out" would have been blocked by the browser on Render |

## Limits

- "Try it out" does not show live tracking, because it waits for the response to end. Use `curl -N` with the token instead.
- `POST /api/eval/actors` and the mock payment endpoint appear only while they are switched on.
