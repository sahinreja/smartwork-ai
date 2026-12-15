package com.smartwork.ai.chat.repository;

import com.smartwork.ai.chat.entity.ChatMessageEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository
        extends JpaRepository<ChatMessageEntity, UUID> {

    /** The whole conversation, oldest first (for the history endpoint). */
    List<ChatMessageEntity>
    findByConversationIdOrderByCreatedAtAsc(
            UUID conversationId
    );

    /** The newest messages of a conversation, newest first. Limit.of(20) → at most 20 rows (SQL LIMIT). */
    List<ChatMessageEntity>
    findByConversationIdOrderByCreatedAtDesc(
            UUID conversationId,
            Limit limit
    );

    /**
     * One row per conversation, most recently active first. There is no conversations table:
     * a conversation is just the messages that share a conversation_id, so this groups them.
     */
    @Query("""
            select m.conversationId as conversationId,
                   (select f.content from ChatMessageEntity f
                     where f.conversationId = m.conversationId and f.role = 'USER'
                     order by f.createdAt
                     limit 1) as title,
                   count(m) as messageCount,
                   max(m.createdAt) as lastMessageAt
              from ChatMessageEntity m
             group by m.conversationId
             order by max(m.createdAt) desc
            """)
    List<ConversationRow> findConversations(Limit limit);

    /** A "projection": Spring Data fills this from the query's column aliases, without loading entities. */
    interface ConversationRow {
        UUID getConversationId();
        String getTitle();
        long getMessageCount();
        Instant getLastMessageAt();
    }

    @Modifying
    @Query("delete from ChatMessageEntity m where m.conversationId = :conversationId")
    int deleteByConversationId(UUID conversationId);
}
