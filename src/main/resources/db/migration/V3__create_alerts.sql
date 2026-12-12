-- Set when a DOWN alert has been sent: the time the outage started. Cleared when the target recovers.
-- Remembering this prevents a new alert on every failed check of the same outage.
ALTER TABLE targets ADD COLUMN alerted_down_since TIMESTAMPTZ;

-- Every alert that was raised, and whether it reached Discord.
CREATE TABLE alerts (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    target_id      BIGINT        NOT NULL REFERENCES targets (id) ON DELETE CASCADE,
    type           VARCHAR(10)   NOT NULL CHECK (type IN ('DOWN', 'RECOVERED')),
    created_at     TIMESTAMPTZ   NOT NULL,
    message        VARCHAR(1000) NOT NULL,
    delivered      BOOLEAN       NOT NULL,
    delivery_error VARCHAR(500)
);

CREATE INDEX idx_alerts_created ON alerts (created_at DESC);
CREATE INDEX idx_alerts_target ON alerts (target_id);
