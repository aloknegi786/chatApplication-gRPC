CREATE TABLE rooms (
    id       BIGSERIAL   PRIMARY KEY,
    name     VARCHAR(64) NOT NULL,
    admin_id BIGINT      NOT NULL REFERENCES users (id)
);
