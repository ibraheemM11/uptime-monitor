-- When each target was last checked, so the scheduler knows which targets are due.
ALTER TABLE targets ADD COLUMN last_checked_at TIMESTAMPTZ;

-- One row per check. Deleting a target deletes its history.
CREATE TABLE check_results (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    target_id        BIGINT       NOT NULL REFERENCES targets (id) ON DELETE CASCADE,
    checked_at       TIMESTAMPTZ  NOT NULL,
    status           VARCHAR(10)  NOT NULL CHECK (status IN ('UP', 'DOWN')),
    http_status      INTEGER,
    response_time_ms INTEGER      NOT NULL,
    error            VARCHAR(500)
);

-- Serves "the latest checks for one target", the most common query.
CREATE INDEX idx_check_results_target_time ON check_results (target_id, checked_at DESC);
