CREATE TABLE messages (
    id           BIGSERIAL   PRIMARY KEY,
    sender_id    BIGINT      NOT NULL REFERENCES users (id),
    receiver_id  BIGINT      NOT NULL REFERENCES users (id),
    text         TEXT        NOT NULL,
    sent_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    delivered_at TIMESTAMPTZ,
    read_at      TIMESTAMPTZ,
    CHECK (sender_id <> receiver_id)
);

CREATE INDEX idx_messages_pair ON messages (sender_id, receiver_id, sent_at);
CREATE INDEX idx_messages_pair_rev ON messages (receiver_id, sender_id, sent_at);
CREATE INDEX idx_messages_undelivered ON messages (receiver_id) WHERE delivered_at IS NULL;
