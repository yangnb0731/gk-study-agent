package org.example.service;

import org.example.dto.cache.StudyDocumentSearchCacheState;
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
public class StudyDocumentSearchCacheService {

    private static final Logger logger = LoggerFactory.getLogger(StudyDocumentSearchCacheService.class);
    private static final String KEY_PREFIX = "cache:rag:docs:v2:";
    private static final String LOCK_PREFIX = "lock:rag:docs:v2:";
    private static final Duration TTL = Duration.ofHours(2);
    private static final Duration LOCK_TTL = Duration.ofSeconds(30);
    private static final int LOCK_WAIT_TIMES = 20;
    private static final long LOCK_WAIT_MILLIS = 200L;

    private final RedisJsonCacheService redisJsonCacheService;
    private final HotQueryStatsService hotQueryStatsService;

    public StudyDocumentSearchCacheService(RedisJsonCacheService redisJsonCacheService,
                                           HotQueryStatsService hotQueryStatsService) {
        this.redisJsonCacheService = redisJsonCacheService;
        this.hotQueryStatsService = hotQueryStatsService;
    }

    public StudyDocumentSearchCacheState getOrLoad(String query, int topK, Supplier<StudyDocumentSearchCacheState> loader) {
        hotQueryStatsService.recordStudyDocumentQuery(query);

        String key = buildKey(query, topK);
        StudyDocumentSearchCacheState cached = redisJsonCacheService.get(key, StudyDocumentSearchCacheState.class);
        if (cached != null) {
            logger.info("命中资料检索 Redis 缓存, topK={}", cached.getTopK());
            return cached;
        }

        String lockKey = LOCK_PREFIX + key.substring(KEY_PREFIX.length());
        String lockValue = UUID.randomUUID().toString();
        RedisJsonCacheService.LockAcquireResult lockResult =
                redisJsonCacheService.tryAcquireLock(lockKey, lockValue, LOCK_TTL);
        if (lockResult == RedisJsonCacheService.LockAcquireResult.ERROR) {
            logger.warn("Redis 不可用，资料检索直接降级执行");
            return loader.get();
        }
        if (lockResult == RedisJsonCacheService.LockAcquireResult.ACQUIRED) {
            try {
                cached = redisJsonCacheService.get(key, StudyDocumentSearchCacheState.class);
                if (cached != null) {
                    logger.info("等待前已由其他请求写入资料检索缓存, topK={}", cached.getTopK());
                    return cached;
                }

                StudyDocumentSearchCacheState loaded = loader.get();
                if (loaded != null) {
                    redisJsonCacheService.set(key, loaded, TTL);
                    logger.info("资料检索结果已写入 Redis 缓存, topK={}", loaded.getTopK());
                }
                return loaded;
            } finally {
                redisJsonCacheService.deleteIfValueEquals(lockKey, lockValue);
            }
        }

        logger.info("资料检索缓存正在重建，等待缓存回填, topK={}", topK);
        cached = waitForCache(key);
        if (cached != null) {
            logger.info("等待后命中资料检索 Redis 缓存, topK={}", cached.getTopK());
            return cached;
        }

        logger.warn("资料检索缓存等待超时，降级执行一次检索, topK={}", topK);
        StudyDocumentSearchCacheState loaded = loader.get();
        if (loaded != null) {
            redisJsonCacheService.set(key, loaded, TTL);
        }
        return loaded;
    }

    public void invalidateAll() {
        long deleted = redisJsonCacheService.deleteByPrefix(KEY_PREFIX);
        logger.info("资料检索 Redis 缓存已清理, deleted={}", deleted);
    }

    private String buildKey(String query, int topK) {
        return KEY_PREFIX + normalizeTopK(topK) + ":" + sha256(normalizeQuery(query));
    }

    private String normalizeQuery(String query) {
        if (query == null) {
            return "";
        }
        return query.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private int normalizeTopK(int topK) {
        if (topK <= 0) {
            return 3;
        }
        return Math.min(topK, 20);
    }

    private StudyDocumentSearchCacheState waitForCache(String key) {
        for (int i = 0; i < LOCK_WAIT_TIMES; i++) {
            sleepQuietly();
            StudyDocumentSearchCacheState cached = redisJsonCacheService.get(key, StudyDocumentSearchCacheState.class);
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
