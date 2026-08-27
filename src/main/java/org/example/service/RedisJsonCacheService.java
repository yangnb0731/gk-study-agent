package org.example.service;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

@Service
public class RedisJsonCacheService {

    private static final Logger logger = LoggerFactory.getLogger(RedisJsonCacheService.class);

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public RedisJsonCacheService(StringRedisTemplate stringRedisTemplate, ObjectMapper objectMapper) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    public <T> T get(String key, Class<T> type) {
        try {
            String value = stringRedisTemplate.opsForValue().get(key);
            if (value == null || value.isBlank()) {
                return null;
            }
            return objectMapper.readValue(value, type);
        } catch (Exception e) {
            logger.warn("Redis 读取失败, key={}", key, e);
            return null;
        }
    }

    public <T> T get(String key, JavaType javaType) {
        try {
            String value = stringRedisTemplate.opsForValue().get(key);
            if (value == null || value.isBlank()) {
                return null;
            }
            return objectMapper.readValue(value, javaType);
        } catch (Exception e) {
            logger.warn("Redis 读取失败, key={}", key, e);
            return null;
        }
    }

    public void set(String key, Object value, Duration ttl) {
        if (key == null || key.isBlank() || value == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            if (ttl == null || ttl.isZero() || ttl.isNegative()) {
                stringRedisTemplate.opsForValue().set(key, json);
            } else {
                stringRedisTemplate.opsForValue().set(key, json, ttl);
            }
        } catch (Exception e) {
            logger.warn("Redis 写入失败, key={}", key, e);
        }
    }

    public void delete(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        try {
            stringRedisTemplate.delete(key);
        } catch (Exception e) {
            logger.warn("Redis 删除失败, key={}", key, e);
        }
    }

    public LockAcquireResult tryAcquireLock(String key, String value, Duration ttl) {
        if (key == null || key.isBlank() || value == null || value.isBlank()) {
            return LockAcquireResult.ERROR;
        }
        try {
            Boolean success = stringRedisTemplate.opsForValue().setIfAbsent(key, value, ttl);
            return Boolean.TRUE.equals(success) ? LockAcquireResult.ACQUIRED : LockAcquireResult.BUSY;
        } catch (Exception e) {
            logger.warn("Redis SETNX 失败, key={}", key, e);
            return LockAcquireResult.ERROR;
        }
    }

    public boolean setIfAbsent(String key, String value, Duration ttl) {
        return tryAcquireLock(key, value, ttl) == LockAcquireResult.ACQUIRED;
    }

    public enum LockAcquireResult {
        ACQUIRED,
        BUSY,
        ERROR
    }

    public boolean deleteIfValueEquals(String key, String expectedValue) {
        if (key == null || key.isBlank() || expectedValue == null || expectedValue.isBlank()) {
            return false;
        }
        try {
            DefaultRedisScript<Long> script = new DefaultRedisScript<>();
            script.setResultType(Long.class);
            script.setScriptText(
                    "if redis.call('get', KEYS[1]) == ARGV[1] then " +
                            "return redis.call('del', KEYS[1]) else return 0 end");
            Long deleted = stringRedisTemplate.execute(script, Collections.singletonList(key), expectedValue);
            return deleted != null && deleted > 0;
        } catch (Exception e) {
            logger.warn("Redis 释放锁失败, key={}", key, e);
            return false;
        }
    }

    public Double incrementZSetScore(String key, String member, double delta, Duration ttl) {
        if (key == null || key.isBlank() || member == null || member.isBlank()) {
            return null;
        }
        try {
            Double score = stringRedisTemplate.opsForZSet().incrementScore(key, member, delta);
            if (ttl != null && !ttl.isZero() && !ttl.isNegative()) {
                stringRedisTemplate.expire(key, ttl);
            }
            return score;
        } catch (Exception e) {
            logger.warn("Redis ZSET 计数失败, key={}", key, e);
            return null;
        }
    }

    public long deleteByPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return 0L;
        }

        Set<String> keys = scanKeys(prefix, 1000);

        if (keys.isEmpty()) {
            return 0L;
        }

        try {
            Long deleted = stringRedisTemplate.delete(keys);
            return deleted == null ? 0L : deleted;
        } catch (Exception e) {
            logger.warn("Redis 批量删除失败, prefix={}", prefix, e);
            return 0L;
        }
    }

    public Set<String> scanKeys(String prefix, int count) {
        if (prefix == null || prefix.isBlank()) {
            return new HashSet<>();
        }

        String match = prefix.endsWith("*") ? prefix : prefix + "*";
        Set<String> keys = new HashSet<>();
        int actualCount = count <= 0 ? 500 : count;
        try (Cursor<String> cursor = stringRedisTemplate.scan(
                ScanOptions.scanOptions().match(match).count(actualCount).build())) {
            if (cursor != null) {
                while (cursor.hasNext()) {
                    keys.add(cursor.next());
                }
            }
        } catch (Exception e) {
            logger.warn("Redis 批量扫描失败, prefix={}", prefix, e);
        }
        return keys;
    }

    public <T> T getOrLoad(String key, Class<T> type, Duration ttl, Supplier<T> loader) {
        T cached = get(key, type);
        if (cached != null) {
            return cached;
        }
        T loaded = loader.get();
        if (loaded != null) {
            set(key, loaded, ttl);
        }
        return loaded;
    }

    public <T> T getOrLoad(String key, JavaType javaType, Duration ttl, Supplier<T> loader) {
        T cached = get(key, javaType);
        if (cached != null) {
            return cached;
        }
        T loaded = loader.get();
        if (loaded != null) {
            set(key, loaded, ttl);
        }
        return loaded;
    }
}
