CREATE TABLE messages (
    id        BIGSERIAL   PRIMARY KEY,
    sender    VARCHAR(64) NOT NULL,
    recipient VARCHAR(64) NOT NULL,
    text      TEXT        NOT NULL,
    sent_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_messages_pair ON messages (sender, recipient, sent_at);
