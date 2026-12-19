package thesis.webplatform.nosql;

import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import thesis.webplatform.account.Account;
import thesis.webplatform.account.AccountPrincipal;
import thesis.webplatform.config.ApiResponses;
import thesis.webplatform.nosql.mongo.MongoReviewService;
import thesis.webplatform.nosql.redis.RedisNoSqlService;
import thesis.webplatform.nosql.search.ProductSearchService;

@RestController
public class NoSqlAdminController {
    private final JdbcTemplate jdbc;
    private final ObjectProvider<MongoReviewService> mongo;
    private final ObjectProvider<RedisNoSqlService> redis;
    private final ObjectProvider<ProductSearchService> search;

    public NoSqlAdminController(JdbcTemplate jdbc, ObjectProvider<MongoReviewService> mongo,
                                ObjectProvider<RedisNoSqlService> redis, ObjectProvider<ProductSearchService> search) {
        this.jdbc = jdbc;
        this.mongo = mongo;
        this.redis = redis;
        this.search = search;
    }

    @GetMapping("/api/admin/nosql/stats")
    public ResponseEntity<Map<String, Object>> stats(@AuthenticationPrincipal AccountPrincipal actor) {
        requireAdmin(actor);
        Map<String, Object> mysql = new LinkedHashMap<>();
        mysql.put("products", jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE immediate_disabled=FALSE", Long.class));
        mysql.put("categories", jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE state='ACTIVE'", Long.class));
        mysql.put("accounts", jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Long.class));
        mysql.put("orders", jdbc.queryForObject("SELECT COUNT(*) FROM orders", Long.class));

        var mSvc = mongo.getIfAvailable();
        var rSvc = redis.getIfAvailable();
        var sSvc = search.getIfAvailable();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("mysql", mysql);
        payload.put("mongodb", mSvc != null ? mSvc.adminStats() : Map.of("connected", false));
        payload.put("redis", rSvc != null ? rSvc.adminStats() : Map.of("connected", false));
        payload.put("elasticsearch", sSvc != null ? sSvc.adminStats() : Map.of("connected", false));
        return ResponseEntity.ok(ApiResponses.success(payload));
    }

    @PostMapping("/api/admin/nosql/reindex")
    public ResponseEntity<Map<String, Object>> reindex(@AuthenticationPrincipal AccountPrincipal actor) {
        requireAdmin(actor);
        var sSvc = search.getIfAvailable();
        var rSvc = redis.getIfAvailable();
        long count = sSvc != null ? sSvc.reindexAll() : 0L;
        if (rSvc != null) {
            rSvc.evictAllProductCaches();
        }
        return ResponseEntity.ok(ApiResponses.success(Map.of("indexed_docs", count, "cache_cleared", rSvc != null)));
    }

    @PostMapping("/api/admin/nosql/promo")
    public ResponseEntity<Map<String, Object>> createPromo(
            @AuthenticationPrincipal AccountPrincipal actor,
            @RequestBody(required = false) Map<String, Object> body) {
        requireAdmin(actor);
        var rSvc = redis.getIfAvailable();
        if (rSvc == null) {
            return ResponseEntity.status(503).body(ApiResponses.error("REDIS_UNAVAILABLE", "Redis chưa sẵn sàng."));
        }
        String code = body != null && body.get("code") != null ? body.get("code").toString().strip() : "NOSQL2026";
        String desc = body != null && body.get("description") != null ? body.get("description").toString().strip()
                : "Ưu đãi demo TTL từ Redis Key-Value";
        long minutes = body != null && body.get("ttl_minutes") instanceof Number n ? Math.max(1, n.longValue()) : 30L;
        rSvc.setTempPromo(code, desc, Duration.ofMinutes(minutes));
        return ResponseEntity.ok(ApiResponses.success(Map.of(
                "code", code,
                "description", desc,
                "ttl_seconds", rSvc.getTempPromoTtlSeconds(code))));
    }

    private static void requireAdmin(AccountPrincipal actor) {
        if (actor == null || actor.role() != Account.Role.ADMIN) {
            throw new thesis.webplatform.catalog.CatalogRequestException(403, "ACCESS_DENIED", "Chỉ quản trị viên mới có quyền.");
        }
    }
}
