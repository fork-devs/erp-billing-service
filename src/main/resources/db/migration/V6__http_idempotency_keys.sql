CREATE TABLE IF NOT EXISTS http_idempotency_keys (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID         NOT NULL,
    idempotency_key       VARCHAR(128) NOT NULL,
    request_method        VARCHAR(16)  NOT NULL,
    request_path          VARCHAR(512) NOT NULL,
    request_hash          VARCHAR(64)  NOT NULL,
    response_status       INT          NOT NULL,
    response_content_type VARCHAR(128),
    response_body         TEXT,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_billing_http_idempotency UNIQUE (tenant_id, request_method, request_path, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_billing_http_idempotency_created_at
    ON http_idempotency_keys (created_at);
