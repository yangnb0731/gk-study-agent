package org.example.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
public class HotQueryStatsService {

    private static final Logger logger = LoggerFactory.getLogger(HotQueryStatsService.class);
    private static final String KEY_PREFIX = "rank:hot:query:";
    private static final Duration TTL = Duration.ofDays(7);
    private static final ZoneId ZONE_ID = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;
    private static final int QUERY_MEMBER_TEXT_LIMIT = 80;

    private final RedisJsonCacheService redisJsonCacheService;

    public HotQueryStatsService(RedisJsonCacheService redisJsonCacheService) {
        this.redisJsonCacheService = redisJsonCacheService;
    }

    public void recordStudyDocumentQuery(String query) {
        record("docs", query);
    }

    public void recordQuestionSimilarityQuery(String query) {
        record("question", query);
    }

    private void record(String scene, String query) {
        String normalizedQuery = normalize(query);
        if (normalizedQuery.isBlank()) {
            return;
        }

        String key = KEY_PREFIX + scene + ":" + LocalDate.now(ZONE_ID).format(DAY_FORMATTER);
        String member = sha256(normalizedQuery) + "|" + abbreviate(normalizedQuery);
        Double score = redisJsonCacheService.incrementZSetScore(key, member, 1D, TTL);
        if (score != null) {
            logger.info("热点查询已计数, scene={}, score={}", scene, score.longValue());
        }
    }

    private String normalize(String query) {
        if (query == null) {
            return "";
        }
        return query.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private String abbreviate(String text) {
        if (text == null || text.length() <= QUERY_MEMBER_TEXT_LIMIT) {
            return text == null ? "" : text;
        }
        return text.substring(0, QUERY_MEMBER_TEXT_LIMIT) + "...";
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
