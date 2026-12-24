# Support Tool Catalog

Four read-only tools, defined in `SupportTools`. The brief shows them with an `orderId` argument. Here the order is fixed by the request instead, so the model cannot choose one. Arguments it sends anyway are ignored.

Every call checks that the caller is the order's customer and reads current data. If a tool fails, the AI attempt ends and a template answers; the model never sees internal errors.

| Tool | Returns |
|---|---|
| `getOrderDetails` | `status`, `item_count`, `total`, `paid` |
| `getOrderTracking` | `status`, `rider_assigned`, `estimated_arrival_minutes`, `arrival_unavailable_reason` |
| `getOrderTimeline` | List of `event` and `minutes_ago`. Events: `PLACED`, `PAID`, `ACCEPTED_BY_RESTAURANT`, `READY`, `RIDER_ASSIGNED`, `PICKED_UP`, `DELIVERED`, `CANCELLED` |
| `getDelayInformation` | `late`, `category`, `slow_step`, `minutes_taken`, `minutes_expected`, `underlying_reason` |

- Missing facts are `null`, or absent from the timeline.
- `arrival_unavailable_reason` uses the same values as live tracking: `NO_RIDER_ASSIGNED`, `RIDER_LOCATION_UNKNOWN`, `RIDER_LOCATION_STALE`, `ORDER_FINISHED`.
- `underlying_reason` is always `NOT_RECORDED` for a late order. See [delay classification](DELAY_CLASSIFICATION.md).
- Item names are left out: restaurants write them, so they could carry instructions to the model.
