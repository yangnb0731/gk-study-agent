package org.example.service;

import org.example.dto.cache.ChatSessionCacheState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ChatSessionCacheService {

    private static final Logger logger = LoggerFactory.getLogger(ChatSessionCacheService.class);
    private static final String KEY_PREFIX = "cache:chat:session:";
    private static final Duration TTL = Duration.ofDays(3);
    private static final Long DEFAULT_USER_ID = 1L;

    private final RedisJsonCacheService redisJsonCacheService;

    public ChatSessionCacheService(RedisJsonCacheService redisJsonCacheService) {
        this.redisJsonCacheService = redisJsonCacheService;
    }

    public ChatSessionCacheState load(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        ChatSessionCacheState state = redisJsonCacheService.get(buildKey(sessionId), ChatSessionCacheState.class);
        if (state != null) {
            logger.info("命中聊天会话 Redis 缓存, sessionId={}", sessionId);
        }
        return state;
    }

    public ChatSessionCacheState createOrLoad(String sessionId) {
        String actualSessionId = normalizeSessionId(sessionId);
        ChatSessionCacheState state = load(actualSessionId);
        if (state != null) {
            return state;
        }
        ChatSessionCacheState created = new ChatSessionCacheState();
        created.setSessionId(actualSessionId);
        created.setUserId(DEFAULT_USER_ID);
        created.setCreateTime(System.currentTimeMillis());
        created.setHistory(new ArrayList<>());
        save(created);
        return created;
    }

    public void save(ChatSessionCacheState state) {
        if (state == null || state.getSessionId() == null || state.getSessionId().isBlank()) {
            return;
        }
        state.setUpdatedAt(System.currentTimeMillis());
        redisJsonCacheService.set(buildKey(state.getSessionId()), state, TTL);
        logger.info("聊天会话已写入 Redis 缓存, sessionId={}", state.getSessionId());
    }

    public void clear(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        redisJsonCacheService.delete(buildKey(sessionId));
    }

    public ChatSessionCacheState fromHistory(String sessionId, long createTime, List<Map<String, String>> history) {
        ChatSessionCacheState state = new ChatSessionCacheState();
        state.setSessionId(sessionId);
        state.setUserId(DEFAULT_USER_ID);
        state.setCreateTime(createTime);
        state.setUpdatedAt(System.currentTimeMillis());
        state.setHistory(history == null ? new ArrayList<>() : new ArrayList<>(history));
        return state;
    }

    public List<ChatSessionCacheState> listRecentSessions(Long userId, int limit) {
        Long actualUserId = normalizeUserId(userId);
        int actualLimit = limit <= 0 ? 50 : Math.min(limit, 100);
        Set<String> keys = redisJsonCacheService.scanKeys(KEY_PREFIX, 1000);
        List<ChatSessionCacheState> sessions = new ArrayList<>();
        for (String key : keys) {
            ChatSessionCacheState state = redisJsonCacheService.get(key, ChatSessionCacheState.class);
            if (state == null || state.getSessionId() == null || state.getSessionId().isBlank()) {
                continue;
            }
            if (state.getHistory() == null || state.getHistory().isEmpty()) {
                continue;
            }
            if (!actualUserId.equals(normalizeUserId(state.getUserId()))) {
                continue;
            }
            sessions.add(state);
        }

        sessions.sort(Comparator.comparingLong(this::resolveUpdatedAt).reversed());
        if (sessions.size() <= actualLimit) {
            return sessions;
        }
        return new ArrayList<>(sessions.subList(0, actualLimit));
    }

    private long resolveUpdatedAt(ChatSessionCacheState state) {
        if (state == null) {
            return 0L;
        }
        return state.getUpdatedAt() > 0 ? state.getUpdatedAt() : state.getCreateTime();
    }

    private Long normalizeUserId(Long userId) {
        return userId == null || userId <= 0 ? DEFAULT_USER_ID : userId;
    }

    private String normalizeSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return UUID.randomUUID().toString();
        }
        return sessionId;
    }

    private String buildKey(String sessionId) {
        return KEY_PREFIX + sessionId;
    }
}
