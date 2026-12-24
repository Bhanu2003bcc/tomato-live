# AI Support Design

`POST /api/support/ask` answers "where is my order?" and "why is it late?" for the customer who placed the order. The AI only chooses which facts to look up and how to phrase them. It is never the source of a fact.

## One request

1. The order is read and its ownership checked. A stranger gets 403 before anything reaches the AI provider.
2. Gemini receives fixed instructions, the customer's question and four [read-only tools](TOOL_CATALOG.md).
3. It calls tools; each call checks ownership again and reads fresh data.
4. Its text is compared with what the tools returned.
5. If anything is wrong, a template answer built from the same facts is sent instead.

`status` in the response always comes from the order, never from the text. `answered_by` is `AI` or `TEMPLATE`.

## When templates are used

- No `AI_PROVIDER_API_KEY` is set. Nothing is then sent to Google.
- The provider fails or takes longer than 12 seconds (`AI_TIMEOUT`). After a provider failure or timeout, each server skips the AI for 30 seconds, so customers do not all wait during an outage.
- 20 AI conversations are already running on this server.
- The model uses more than 4 turns or 8 tool calls, or asks for a tool that does not exist.
- The answer check refuses the text, or the order's status changed while the model was writing.

## Prompt injection

Instructions tell the model to treat the customer's message only as a question, but safety does not depend on it obeying. The tools take no arguments and are tied to the caller and order of the request, so a fully obedient model still cannot reach another order. There is no tool that changes data or runs SQL.

## Answer check

An AI answer is refused if it:

- used no tool, or mentions a delay without calling `getDelayInformation`;
- contains a number that no tool returned, or a duration written in words;
- gives an arrival time other than the estimate;
- claims delivery, cancellation, pickup, readiness, a rider or lateness that the facts contradict;
- mentions things the system never knows, such as traffic, weather, refunds or a rider's name;
- is not in English, because the rules read English only.

**Limits.** These are text rules, not understanding. An unusual wording could state something false without being caught, and some correct answers are refused and replaced by a template.

## Data sent to Google

The customer's question, and tool results without names, IDs, addresses or coordinates. Whatever customers type in the question is sent as written. On Google's free tier this content may be used to improve Google's products; on the paid tier it is not ([pricing](https://ai.google.dev/gemini-api/docs/pricing), read 2026-12-24). Use the paid tier for real customers.

Questions and answers are not logged. The API key is removed from error messages before they are logged.

## Not verified

No real Gemini answer has been seen yet, because no key was available. The real client was tested against a local stand-in, and Google's server was reached with an invalid key to check error handling. Answer quality, speed and how often the check refuses real answers are unknown.
