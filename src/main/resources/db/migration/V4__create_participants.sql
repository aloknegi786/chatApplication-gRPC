CREATE TABLE participants (
    id                BIGSERIAL PRIMARY KEY,
    room_id           BIGINT    NOT NULL REFERENCES rooms (id) ON DELETE CASCADE,
    user_id           BIGINT    NOT NULL REFERENCES users (id),
    last_delivered_id BIGINT    NOT NULL DEFAULT 0,
    last_read_id      BIGINT    NOT NULL DEFAULT 0,
    UNIQUE (room_id, user_id)
);

CREATE INDEX idx_participants_user ON participants (user_id);
