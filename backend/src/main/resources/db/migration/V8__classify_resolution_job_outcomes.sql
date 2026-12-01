ALTER TABLE resolution_jobs ADD COLUMN outcome text;

UPDATE resolution_jobs
SET outcome = CASE
    WHEN status = 'COMPLETED' THEN 'MATCHED'
    WHEN last_error LIKE '%I/O error%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%502 Bad Gateway%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%503 Service Unavailable%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%Gateway Timeout%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%429%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%504%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%408%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE '%Overpass remark indicates error%' THEN 'TRANSPORT_FAILURE'
    WHEN last_error LIKE 'Placeholder title cannot be geocoded' THEN 'INVALID_INPUT'
    ELSE 'NO_MATCH'
END
WHERE status IN ('COMPLETED', 'SKIPPED');

ALTER TABLE resolution_jobs
    ADD CONSTRAINT resolution_jobs_outcome_check
    CHECK (outcome IS NULL OR outcome IN ('MATCHED', 'NO_MATCH', 'TRANSPORT_FAILURE', 'INVALID_INPUT'));

CREATE INDEX idx_resolution_jobs_retryable
    ON resolution_jobs (user_id, updated_at)
    WHERE outcome = 'TRANSPORT_FAILURE';
