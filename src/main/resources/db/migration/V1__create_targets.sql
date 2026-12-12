-- A target is a web service that should be monitored.
CREATE TABLE targets (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             VARCHAR(100)  NOT NULL,
    url              VARCHAR(2000) NOT NULL,
    interval_seconds INTEGER       NOT NULL CHECK (interval_seconds >= 60),
    expected_status  INTEGER       NOT NULL CHECK (expected_status BETWEEN 100 AND 599),
    enabled          BOOLEAN       NOT NULL,
    created_at       TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_targets_url UNIQUE (url)
);
