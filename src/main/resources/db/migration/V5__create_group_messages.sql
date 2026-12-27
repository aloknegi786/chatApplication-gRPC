CREATE TABLE group_messages (
    id        BIGSERIAL   PRIMARY KEY,
    room_id   BIGINT      NOT NULL REFERENCES rooms (id) ON DELETE CASCADE,
    sender_id BIGINT      NOT NULL REFERENCES users (id),
    text      TEXT        NOT NULL,
    sent_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_group_messages_room ON group_messages (room_id, id);
