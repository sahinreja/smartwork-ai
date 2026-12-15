
CREATE TABLE chat_messages (
                               id UUID PRIMARY KEY,
                               conversation_id UUID NOT NULL,
                               role VARCHAR(20) NOT NULL,
                               content TEXT NOT NULL,
                               created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_chat_messages_conversation
    ON chat_messages(conversation_id, created_at);
