# ADR-0006: Enrichment Provider-Outage Deferral and Photon Fallback

## Context
Public Overpass mirrors return 502 or HTML under load, and the previous classification burned one job attempt per failed batch. A multi-hour outage pushed 1,636 jobs to `attempts=2` and churned the queue without progress. Photon was consulted only after a successful Overpass response, so an Overpass outage stopped enrichment entirely.

## Decision
Classify transport errors, endpoint-level 4xx, 5xx, blank and malformed Overpass/Photon responses as `Unavailable` and defer the job without incrementing `attempts`: by `app.enrichment.provider-cooldown-seconds` (300 s), or 30 minutes when Photon confirms no match during an Overpass outage. When an Overpass batch fails, try Geoapify when configured and then Photon per target before deferring; Photon is also tried after a Geoapify miss, auth failure or quota deferral. Keep query-level Overpass errors (valid JSON carrying an error remark) as transient failures. Widen approximate matching for area categories and localities, and allow explicit rechecks of `NO_MATCH` skips through the retry endpoint.

## Consequences
An outage costs one cooldown instead of the retry budget, so jobs survive arbitrarily long provider downtime. Photon becomes a first-class fallback. The cooldown bounds retry traffic, and operators can requeue no-match skips after matcher changes.
