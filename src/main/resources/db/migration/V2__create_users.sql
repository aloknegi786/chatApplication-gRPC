CREATE TABLE users (
    username   VARCHAR(64) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Anyone who already appears in a conversation is a known user.
INSERT INTO users (username)
SELECT sender FROM messages
UNION
SELECT recipient FROM messages;
