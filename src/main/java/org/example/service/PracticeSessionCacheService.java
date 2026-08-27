package org.example.service;

import org.example.dto.cache.PracticeSessionCacheState;
import org.example.dto.practice.PracticeAnswerItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class PracticeSessionCacheService {

    private static final Logger logger = LoggerFactory.getLogger(PracticeSessionCacheService.class);
    private static final String KEY_PREFIX = "cache:practice:session:";
    private static final Duration TTL = Duration.ofDays(7);

    private final RedisJsonCacheService redisJsonCacheService;

    public PracticeSessionCacheService(RedisJsonCacheService redisJsonCacheService) {
        this.redisJsonCacheService = redisJsonCacheService;
    }

    public PracticeSessionCacheState load(Long sessionId) {
        if (sessionId == null) {
            return null;
        }
        PracticeSessionCacheState state = redisJsonCacheService.get(buildKey(sessionId), PracticeSessionCacheState.class);
        if (state != null) {
            logger.info("命中练习会话 Redis 缓存, sessionId={}", sessionId);
        }
        return state;
    }

    public void saveGeneratedSession(Long sessionId,
                                     Long userId,
                                     String sessionType,
                                     String sourceText,
                                     List<Long> questionIds) {
        if (sessionId == null) {
            return;
        }
        PracticeSessionCacheState state = load(sessionId);
        if (state == null) {
            state = new PracticeSessionCacheState();
            state.setSessionId(sessionId);
            state.setCreatedAt(System.currentTimeMillis());
        }
        ensureCollections(state);
        state.setUserId(userId);
        state.setSessionType(sessionType);
        state.setStatus("ongoing");
        state.setSourceText(sourceText);
        state.setUpdatedAt(System.currentTimeMillis());
        state.getQuestionIds().clear();
        if (questionIds != null) {
            for (Long questionId : questionIds) {
                if (questionId != null) {
                    state.getQuestionIds().add(questionId);
                }
            }
        }
        redisJsonCacheService.set(buildKey(sessionId), state, TTL);
        logger.info("练习会话已写入 Redis 缓存, sessionId={}, questions={}", sessionId, state.getQuestionIds().size());
    }

    public void saveSubmittedAnswers(Long sessionId, Long userId, String status, List<PracticeAnswerItem> answers) {
        if (sessionId == null) {
            return;
        }
        PracticeSessionCacheState state = load(sessionId);
        if (state == null) {
            state = new PracticeSessionCacheState();
            state.setSessionId(sessionId);
            state.setCreatedAt(System.currentTimeMillis());
        }
        ensureCollections(state);
        state.setUserId(userId);
        state.setStatus(status);
        state.setUpdatedAt(System.currentTimeMillis());
        state.getAnswers().clear();
        if (answers != null) {
            for (PracticeAnswerItem answer : answers) {
                if (answer != null && answer.getQuestionId() != null) {
                    state.getAnswers().put(answer.getQuestionId(), answer.getUserAnswer());
                }
            }
        }
        redisJsonCacheService.set(buildKey(sessionId), state, TTL);
        logger.info("练习会话答题状态已写入 Redis 缓存, sessionId={}, answers={}", sessionId, state.getAnswers().size());
    }

    public void clear(Long sessionId) {
        if (sessionId == null) {
            return;
        }
        redisJsonCacheService.delete(buildKey(sessionId));
    }

    private String buildKey(Long sessionId) {
        return KEY_PREFIX + sessionId;
    }

    private void ensureCollections(PracticeSessionCacheState state) {
        if (state.getQuestionIds() == null) {
            state.setQuestionIds(new ArrayList<>());
        }
        if (state.getAnswers() == null) {
            state.setAnswers(new java.util.LinkedHashMap<>());
        }
    }
}
