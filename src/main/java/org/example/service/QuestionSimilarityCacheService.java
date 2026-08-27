package org.example.service;

import org.example.dto.cache.QuestionSimilarityCacheState;
import org.example.dto.question.QuestionSimilarityRequest;
import org.example.dto.question.QuestionSimilarityResponse;
import org.example.dto.question.SimilarQuestionItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class QuestionSimilarityCacheService {

    private static final Logger logger = LoggerFactory.getLogger(QuestionSimilarityCacheService.class);
    private static final String KEY_PREFIX = "cache:question:similar:v2:";
    private static final String LOCK_PREFIX = "lock:question:similar:v2:";
    private static final Duration TTL = Duration.ofHours(2);
    private static final Duration LOCK_TTL = Duration.ofSeconds(30);
    private static final int LOCK_WAIT_TIMES = 20;
    private static final long LOCK_WAIT_MILLIS = 200L;

    private final RedisJsonCacheService redisJsonCacheService;
    private final HotQueryStatsService hotQueryStatsService;

    public QuestionSimilarityCacheService(RedisJsonCacheService redisJsonCacheService,
                                          HotQueryStatsService hotQueryStatsService) {
        this.redisJsonCacheService = redisJsonCacheService;
        this.hotQueryStatsService = hotQueryStatsService;
    }

    public QuestionSimilarityResponse getOrLoad(QuestionSimilarityRequest request,
                                                Supplier<QuestionSimilarityResponse> loader) {
        hotQueryStatsService.recordQuestionSimilarityQuery(request == null ? null : request.getQuestion());

        String key = buildKey(request);
        QuestionSimilarityCacheState cached = redisJsonCacheService.get(key, QuestionSimilarityCacheState.class);
        if (cached != null) {
            logger.info("命中相似题 Redis 缓存, topK={}", cached.getTopK());
            return toResponse(cached);
        }

        String lockKey = LOCK_PREFIX + key.substring(KEY_PREFIX.length());
        String lockValue = UUID.randomUUID().toString();
        RedisJsonCacheService.LockAcquireResult lockResult =
                redisJsonCacheService.tryAcquireLock(lockKey, lockValue, LOCK_TTL);
        if (lockResult == RedisJsonCacheService.LockAcquireResult.ERROR) {
            logger.warn("Redis 不可用，相似题检索直接降级执行");
            return loader.get();
        }
        if (lockResult == RedisJsonCacheService.LockAcquireResult.ACQUIRED) {
            try {
                cached = redisJsonCacheService.get(key, QuestionSimilarityCacheState.class);
                if (cached != null) {
                    logger.info("等待前已由其他请求写入相似题缓存, topK={}", cached.getTopK());
                    return toResponse(cached);
                }

                QuestionSimilarityResponse loaded = loader.get();
                if (loaded != null) {
                    redisJsonCacheService.set(key, toState(request, loaded), TTL);
                    logger.info("相似题结果已写入 Redis 缓存, topK={}", loaded.getTopK());
                }
                return loaded;
            } finally {
                redisJsonCacheService.deleteIfValueEquals(lockKey, lockValue);
            }
        }

        logger.info("相似题缓存正在重建，等待缓存回填, topK={}", request == null ? null : request.getTopK());
        cached = waitForCache(key);
        if (cached != null) {
            logger.info("等待后命中相似题 Redis 缓存, topK={}", cached.getTopK());
            return toResponse(cached);
        }

        logger.warn("相似题缓存等待超时，降级执行一次检索, topK={}", request == null ? null : request.getTopK());
        QuestionSimilarityResponse loaded = loader.get();
        if (loaded != null) {
            redisJsonCacheService.set(key, toState(request, loaded), TTL);
        }
        return loaded;
    }

    public void invalidateAll() {
        long deleted = redisJsonCacheService.deleteByPrefix(KEY_PREFIX);
        logger.info("相似题 Redis 缓存已清理, deleted={}", deleted);
    }

    private QuestionSimilarityResponse toResponse(QuestionSimilarityCacheState state) {
        QuestionSimilarityResponse response = new QuestionSimilarityResponse();
        response.setQuery(state.getQuery());
        response.setTopK(state.getTopK() == null ? 0 : state.getTopK());
        if (state.getItems() != null) {
            response.getItems().addAll(state.getItems());
        }
        return response;
    }

    private QuestionSimilarityCacheState toState(QuestionSimilarityRequest request, QuestionSimilarityResponse response) {
        QuestionSimilarityCacheState state = new QuestionSimilarityCacheState();
        state.setQuery(request == null ? null : request.getQuestion());
        state.setTopK(response == null ? null : response.getTopK());
        state.setCachedAt(System.currentTimeMillis());
        if (response != null && response.getItems() != null) {
            state.getItems().addAll(response.getItems());
        }
        return state;
    }

    private String buildKey(QuestionSimilarityRequest request) {
        String question = request == null ? "" : request.getQuestion();
        Integer topK = request == null ? null : request.getTopK();
        return KEY_PREFIX + normalizeTopK(topK) + ":" + sha256(normalizeQuestion(question));
    }

    private String normalizeQuestion(String question) {
        if (question == null) {
            return "";
        }
        return question.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private int normalizeTopK(Integer topK) {
        if (topK == null || topK <= 0) {
            return 10;
        }
        return Math.min(topK, 20);
    }

    private QuestionSimilarityCacheState waitForCache(String key) {
        for (int i = 0; i < LOCK_WAIT_TIMES; i++) {
            sleepQuietly();
            QuestionSimilarityCacheState cached = redisJsonCacheService.get(key, QuestionSimilarityCacheState.class);
            if (cached != null) {
                return cached;
            }
        }
        return null;
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(LOCK_WAIT_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : hash) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
