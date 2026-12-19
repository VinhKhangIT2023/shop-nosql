package thesis.webplatform.nosql.redis;

import java.time.Duration;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import thesis.webplatform.catalog.CatalogReadService;
import thesis.webplatform.catalog.standalone.CatalogLocalPublishedEvent;

/**
 * Redis Key-Value Store integration:
 * 1) Product & Category JSON Cache with TTL
 * 2) Real-time Leaderboards (Sorted Sets: views, sold, search keywords)
 * 3) User/Guest Recently Viewed Products (List with 7-day TTL)
 * 4) Temporary Flash Promo / OTP Cache (String with short TTL)
 */
@Service
public class RedisNoSqlService {
    private static final Logger log = LoggerFactory.getLogger(RedisNoSqlService.class);

    public static final String KEY_PRODUCT_PREFIX = "cache:product:";
    public static final String KEY_CATEGORIES = "cache:categories";
    public static final String KEY_VIEWS_ZSET = "leaderboard:products:views";
    public static final String KEY_SOLD_ZSET = "leaderboard:products:sold";
    public static final String KEY_SEARCH_ZSET = "leaderboard:search:keywords";
    public static final String KEY_RECENT_PREFIX = "recent:views:";
    public static final String KEY_CACHE_METRICS = "metrics:redis:cache";
    public static final String KEY_PROMO_PREFIX = "promo:flash:";

    private static final Duration PRODUCT_CACHE_TTL = Duration.ofMinutes(10);
    private static final Duration CATEGORY_CACHE_TTL = Duration.ofMinutes(30);
    private static final Duration RECENT_VIEWS_TTL = Duration.ofDays(7);

    public record LeaderboardEntry(String id, long score, CatalogReadService.Card card) {}
    public record KeywordScore(String keyword, long count) {}
    public record RedisAdminStats(boolean connected, long totalKeys, long cacheHits, long cacheMisses,
                                  long viewLeaderboardSize, long soldLeaderboardSize, long keywordLeaderboardSize) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public RedisNoSqlService(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public Optional<CatalogReadService.Card> getCachedProduct(String productId) {
        try {
            String raw = redis.opsForValue().get(KEY_PRODUCT_PREFIX + productId);
            if (raw != null) {
                redis.opsForHash().increment(KEY_CACHE_METRICS, "hits", 1);
                return Optional.of(json.readValue(raw, CatalogReadService.Card.class));
            }
            redis.opsForHash().increment(KEY_CACHE_METRICS, "misses", 1);
        } catch (Exception ex) {
            log.debug("Redis getCachedProduct skipped: {}", ex.getMessage());
        }
        return Optional.empty();
    }

    public void cacheProduct(CatalogReadService.Card card) {
        if (card == null) return;
        try {
            redis.opsForValue().set(KEY_PRODUCT_PREFIX + card.product_id(), json.writeValueAsString(card), PRODUCT_CACHE_TTL);
        } catch (Exception ex) {
            log.debug("Redis cacheProduct skipped: {}", ex.getMessage());
        }
    }

    public Optional<List<CatalogReadService.Category>> getCachedCategories() {
        try {
            String raw = redis.opsForValue().get(KEY_CATEGORIES);
            if (raw != null) {
                redis.opsForHash().increment(KEY_CACHE_METRICS, "hits", 1);
                return Optional.of(json.readValue(raw, new TypeReference<>() {}));
            }
            redis.opsForHash().increment(KEY_CACHE_METRICS, "misses", 1);
        } catch (Exception ex) {
            log.debug("Redis getCachedCategories skipped: {}", ex.getMessage());
        }
        return Optional.empty();
    }

    public void cacheCategories(List<CatalogReadService.Category> categories) {
        if (categories == null) return;
        try {
            redis.opsForValue().set(KEY_CATEGORIES, json.writeValueAsString(categories), CATEGORY_CACHE_TTL);
        } catch (Exception ex) {
            log.debug("Redis cacheCategories skipped: {}", ex.getMessage());
        }
    }

    public void evictProduct(String productId) {
        if (productId == null) return;
        try {
            redis.delete(KEY_PRODUCT_PREFIX + productId);
        } catch (Exception ex) {
            log.debug("Redis evictProduct skipped: {}", ex.getMessage());
        }
    }

    public void evictAllProductCaches() {
        try {
            redis.delete(KEY_CATEGORIES);
            Set<String> keys = redis.keys(KEY_PRODUCT_PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (Exception ex) {
            log.debug("Redis evictAllProductCaches skipped: {}", ex.getMessage());
        }
    }

    @EventListener
    public void onCatalogUpdated(CatalogLocalPublishedEvent event) {
        if (event.fullCatalog() || event.productId() == null) {
            evictAllProductCaches();
        } else {
            evictProduct(event.productId());
        }
    }

    public void recordProductView(String ownerKey, String productId) {
        if (productId == null || productId.isBlank()) return;
        try {
            redis.opsForZSet().incrementScore(KEY_VIEWS_ZSET, productId, 1.0);
            if (ownerKey != null && !ownerKey.isBlank()) {
                String key = KEY_RECENT_PREFIX + ownerKey;
                redis.opsForList().remove(key, 0, productId);
                redis.opsForList().leftPush(key, productId);
                redis.opsForList().trim(key, 0, 9);
                redis.expire(key, RECENT_VIEWS_TTL);
            }
        } catch (Exception ex) {
            log.debug("Redis recordProductView skipped: {}", ex.getMessage());
        }
    }

    public void recordProductSold(String productId, long quantity) {
        if (productId == null || quantity <= 0) return;
        try {
            redis.opsForZSet().incrementScore(KEY_SOLD_ZSET, productId, (double) quantity);
        } catch (Exception ex) {
            log.debug("Redis recordProductSold skipped: {}", ex.getMessage());
        }
    }

    public void recordSearchKeyword(String keyword) {
        if (keyword == null) return;
        String normalized = keyword.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() < 2 || normalized.length() > 80) return;
        try {
            redis.opsForZSet().incrementScore(KEY_SEARCH_ZSET, normalized, 1.0);
        } catch (Exception ex) {
            log.debug("Redis recordSearchKeyword skipped: {}", ex.getMessage());
        }
    }

    public List<String> recentViewedIds(String ownerKey, int limit) {
        if (ownerKey == null || ownerKey.isBlank()) return List.of();
        try {
            List<String> ids = redis.opsForList().range(KEY_RECENT_PREFIX + ownerKey, 0, Math.max(0, limit - 1));
            return ids == null ? List.of() : ids;
        } catch (Exception ex) {
            return List.of();
        }
    }

    public List<Map.Entry<String, Long>> topViewedIds(int limit) {
        return topFromZSet(KEY_VIEWS_ZSET, limit);
    }

    public List<Map.Entry<String, Long>> topSoldIds(int limit) {
        return topFromZSet(KEY_SOLD_ZSET, limit);
    }

    public List<KeywordScore> topSearchKeywords(int limit) {
        return topFromZSet(KEY_SEARCH_ZSET, limit).stream()
                .map(e -> new KeywordScore(e.getKey(), e.getValue()))
                .toList();
    }

    public void setTempPromo(String code, String description, Duration ttl) {
        try {
            redis.opsForValue().set(KEY_PROMO_PREFIX + code, description, ttl);
        } catch (Exception ex) {
            log.debug("Redis setTempPromo skipped: {}", ex.getMessage());
        }
    }

    public String getTempPromo(String code) {
        try {
            return redis.opsForValue().get(KEY_PROMO_PREFIX + code);
        } catch (Exception ex) {
            return null;
        }
    }

    public Long getTempPromoTtlSeconds(String code) {
        try {
            return redis.getExpire(KEY_PROMO_PREFIX + code);
        } catch (Exception ex) {
            return -1L;
        }
    }

    public boolean isLeaderboardEmpty() {
        try {
            Long count = redis.opsForZSet().zCard(KEY_VIEWS_ZSET);
            return count == null || count == 0;
        } catch (Exception ex) {
            return false;
        }
    }

    public RedisAdminStats adminStats() {
        try {
            Long dbSize = redis.execute(conn -> conn.serverCommands().dbSize(), true);
            Object hitsObj = redis.opsForHash().get(KEY_CACHE_METRICS, "hits");
            Object missesObj = redis.opsForHash().get(KEY_CACHE_METRICS, "misses");
            long hits = hitsObj == null ? 0L : Long.parseLong(hitsObj.toString());
            long misses = missesObj == null ? 0L : Long.parseLong(missesObj.toString());
            long viewsSize = zeroIfNull(redis.opsForZSet().zCard(KEY_VIEWS_ZSET));
            long soldSize = zeroIfNull(redis.opsForZSet().zCard(KEY_SOLD_ZSET));
            long kwSize = zeroIfNull(redis.opsForZSet().zCard(KEY_SEARCH_ZSET));
            return new RedisAdminStats(true, zeroIfNull(dbSize), hits, misses, viewsSize, soldSize, kwSize);
        } catch (Exception ex) {
            log.warn("Redis adminStats unavailable: {}", ex.getMessage());
            return new RedisAdminStats(false, 0, 0, 0, 0, 0, 0);
        }
    }

    private List<Map.Entry<String, Long>> topFromZSet(String key, int limit) {
        try {
            Set<ZSetOperations.TypedTuple<String>> tuples =
                    redis.opsForZSet().reverseRangeWithScores(key, 0, Math.max(0, limit - 1));
            if (tuples == null) return List.of();
            List<Map.Entry<String, Long>> out = new ArrayList<>();
            for (var t : tuples) {
                if (t.getValue() != null && t.getScore() != null) {
                    out.add(Map.entry(t.getValue(), t.getScore().longValue()));
                }
            }
            return out;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static long zeroIfNull(Long n) {
        return n == null ? 0L : n;
    }
}
