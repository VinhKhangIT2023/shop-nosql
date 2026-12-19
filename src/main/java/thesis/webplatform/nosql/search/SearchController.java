package thesis.webplatform.nosql.search;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import thesis.webplatform.catalog.CatalogReadService;
import thesis.webplatform.config.ApiResponses;
import thesis.webplatform.nosql.redis.RedisNoSqlService;

@RestController
public class SearchController {
    private final ProductSearchService searchService;
    private final CatalogReadService catalog;
    private final ObjectProvider<RedisNoSqlService> redis;

    public SearchController(ProductSearchService searchService, CatalogReadService catalog,
                            ObjectProvider<RedisNoSqlService> redis) {
        this.searchService = searchService;
        this.catalog = catalog;
        this.redis = redis;
    }

    @GetMapping("/api/search/products")
    public ResponseEntity<Map<String, Object>> search(
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(name = "category_id", required = false) String categoryId,
            @RequestParam(required = false) String brand,
            @RequestParam(name = "min_price_vnd", required = false) BigDecimal minPrice,
            @RequestParam(name = "max_price_vnd", required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = "relevance") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var r = redis.getIfAvailable();
        if (r != null && !keyword.isBlank()) {
            r.recordSearchKeyword(keyword);
        }
        var esResult = searchService.search(keyword, categoryId, brand, minPrice, maxPrice, sort, page, size);
        if (esResult.isPresent()) {
            return ResponseEntity.ok(ApiResponses.success(esResult.get()));
        }
        var fallback = catalog.list(new CatalogReadService.Filter(keyword, categoryId, minPrice, maxPrice, page, size));
        return ResponseEntity.ok(ApiResponses.success(Map.of(
                "engine", "mysql-fallback",
                "tookMs", 0,
                "total", fallback.total(),
                "page", fallback.page(),
                "size", fallback.size(),
                "items", fallback.items(),
                "brands", List.of(),
                "categories", List.of())));
    }

    @GetMapping("/api/search/suggest")
    public ResponseEntity<Map<String, Object>> suggest(@RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok(ApiResponses.success(searchService.suggest(q)));
    }
}
