package thesis.webplatform.nosql.redis;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import thesis.webplatform.account.AccountPrincipal;
import thesis.webplatform.catalog.CatalogReadService;
import thesis.webplatform.config.ApiResponses;

@Controller
public class TrendingController {
    private final RedisNoSqlService redis;
    private final CatalogReadService catalog;

    public TrendingController(RedisNoSqlService redis, CatalogReadService catalog) {
        this.redis = redis;
        this.catalog = catalog;
    }

    @GetMapping("/trending")
    public String page(@AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request, Model model) {
        String ownerKey = ownerKey(account, request);
        model.addAttribute("topViewed", resolveCards(redis.topViewedIds(10)));
        model.addAttribute("topSold", resolveCards(redis.topSoldIds(10)));
        model.addAttribute("topKeywords", redis.topSearchKeywords(12));
        model.addAttribute("recentViewed", resolveRecentCards(redis.recentViewedIds(ownerKey, 6)));
        model.addAttribute("flashPromo", redis.getTempPromo("NOSQL2026"));
        model.addAttribute("flashPromoTtl", redis.getTempPromoTtlSeconds("NOSQL2026"));
        return "catalog/trending";
    }

    @GetMapping("/api/trending")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> api(@AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request) {
        String ownerKey = ownerKey(account, request);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("top_viewed", resolveCards(redis.topViewedIds(10)));
        data.put("top_sold", resolveCards(redis.topSoldIds(10)));
        data.put("top_keywords", redis.topSearchKeywords(12));
        data.put("recent_viewed", resolveRecentCards(redis.recentViewedIds(ownerKey, 6)));
        data.put("flash_promo", Map.of(
                "code", "NOSQL2026",
                "description", String.valueOf(redis.getTempPromo("NOSQL2026")),
                "ttl_seconds", redis.getTempPromoTtlSeconds("NOSQL2026")));
        return ResponseEntity.ok(ApiResponses.success(data));
    }

    private List<RedisNoSqlService.LeaderboardEntry> resolveCards(List<Map.Entry<String, Long>> entries) {
        List<RedisNoSqlService.LeaderboardEntry> out = new ArrayList<>();
        for (var e : entries) {
            try {
                CatalogReadService.Card card = catalog.detail(e.getKey());
                out.add(new RedisNoSqlService.LeaderboardEntry(e.getKey(), e.getValue(), card));
            } catch (Exception ignored) {
                // Skip unavailable/retired products
            }
        }
        return out;
    }

    private List<CatalogReadService.Card> resolveRecentCards(List<String> ids) {
        List<CatalogReadService.Card> out = new ArrayList<>();
        for (String id : ids) {
            try {
                out.add(catalog.detail(id));
            } catch (Exception ignored) {}
        }
        return out;
    }

    public static String ownerKey(AccountPrincipal account, HttpServletRequest request) {
        if (account != null) {
            return "member:" + account.id();
        }
        var session = request.getSession(false);
        return session == null ? null : "guest:" + session.getId();
    }
}
