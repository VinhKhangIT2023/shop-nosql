package thesis.webplatform.catalog;

import java.math.BigDecimal;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import thesis.webplatform.account.AccountPrincipal;
import thesis.webplatform.config.ApiResponses;
import thesis.webplatform.config.PaginationTokens;
import thesis.webplatform.nosql.mongo.MongoReviewService;
import thesis.webplatform.nosql.redis.RedisNoSqlService;
import thesis.webplatform.nosql.redis.TrendingController;
import thesis.webplatform.nosql.search.ProductSearchDocument;
import thesis.webplatform.nosql.search.ProductSearchService;

@Controller
public class CatalogController {
    private final CatalogReadService catalog;
    private final ObjectProvider<RedisNoSqlService> redis;
    private final ObjectProvider<MongoReviewService> mongo;
    private final ObjectProvider<ProductSearchService> search;

    @Autowired
    public CatalogController(CatalogReadService catalog,
                             ObjectProvider<RedisNoSqlService> redis,
                             ObjectProvider<MongoReviewService> mongo,
                             ObjectProvider<ProductSearchService> search) {
        this.catalog = catalog;
        this.redis = redis;
        this.mongo = mongo;
        this.search = search;
    }

    public CatalogController(CatalogReadService catalog) {
        this(catalog, null, null, null);
    }

    private CatalogReadService.Filter filter(String keyword, String category, BigDecimal min, BigDecimal max, int page, int size) {
        return new CatalogReadService.Filter(keyword, category, min, max, page, size);
    }

    @GetMapping("/products")
    public String list(@RequestParam(defaultValue = "") String keyword,
                       @RequestParam(name = "category_id", required = false) String category,
                       @RequestParam(required = false) String brand,
                       @RequestParam(name = "min_price_vnd", required = false) BigDecimal min,
                       @RequestParam(name = "max_price_vnd", required = false) BigDecimal max,
                       @RequestParam(defaultValue = "relevance") String sort,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "20") int size,
                       Model model) {
        var filter = filter(keyword, category, min, max, page, size);
        var rSvc = redis == null ? null : redis.getIfAvailable();
        if (rSvc != null && !filter.keyword().isEmpty()) {
            rSvc.recordSearchKeyword(filter.keyword());
        }

        CatalogReadService.Page catalogPage = null;
        var sSvc = search == null ? null : search.getIfAvailable();
        if (sSvc != null) {
            var esOpt = sSvc.search(filter.keyword(), filter.categoryId(), brand, filter.minPrice(), filter.maxPrice(), sort, filter.page(), filter.size());
            if (esOpt.isPresent()) {
                var es = esOpt.get();
                if (es.total() > 0 || !filter.keyword().isEmpty() || (brand != null && !brand.isBlank())) {
                    var base = catalog.list(new CatalogReadService.Filter("", null, null, null, 0, 1));
                    List<CatalogReadService.Card> cards = es.items().stream().map(this::toCard).toList();
                    catalogPage = new CatalogReadService.Page(
                            base.publication_state(), base.generation_id(), es.page(), es.size(), es.total(), cards, base.categories());
                    model.addAttribute("searchEngine", es.engine());
                    model.addAttribute("searchTookMs", es.tookMs());
                    model.addAttribute("brandFacets", es.brands());
                }
            }
        }
        if (catalogPage == null) {
            catalogPage = catalog.list(filter);
            model.addAttribute("searchEngine", "mysql");
            model.addAttribute("searchTookMs", 0L);
            model.addAttribute("brandFacets", List.of());
        }
        model.addAttribute("catalog", catalogPage);
        model.addAttribute("filter", filter);
        model.addAttribute("selectedBrand", brand == null ? "" : brand);
        model.addAttribute("selectedSort", sort);
        model.addAttribute("paginationPages", PaginationTokens.build(filter.page(), catalogPage.total(), filter.size()));
        model.addAttribute("totalPages", PaginationTokens.totalPages(catalogPage.total(), filter.size()));
        return "catalog/list";
    }

    @GetMapping("/products/{productId}")
    public String detail(@PathVariable String productId,
                         @AuthenticationPrincipal AccountPrincipal account,
                         HttpServletRequest request,
                         Model model) {
        var rSvc = redis == null ? null : redis.getIfAvailable();
        CatalogReadService.Card card = null;
        boolean cacheHit = false;
        if (rSvc != null) {
            var cached = rSvc.getCachedProduct(productId);
            if (cached.isPresent()) {
                card = cached.get();
                cacheHit = true;
            }
        }
        if (card == null) {
            card = catalog.detail(productId);
            if (rSvc != null) {
                rSvc.cacheProduct(card);
            }
        }
        if (rSvc != null) {
            String ownerKey = TrendingController.ownerKey(account, request);
            rSvc.recordProductView(ownerKey, productId);
            List<CatalogReadService.Card> recentCards = new ArrayList<>();
            for (String recentId : rSvc.recentViewedIds(ownerKey, 5)) {
                if (!recentId.equals(productId)) {
                    try {
                        recentCards.add(catalog.detail(recentId));
                    } catch (Exception ignored) {}
                }
            }
            model.addAttribute("recentViewed", recentCards);
        } else {
            model.addAttribute("recentViewed", List.of());
        }

        var mSvc = mongo == null ? null : mongo.getIfAvailable();
        if (mSvc != null) {
            model.addAttribute("reviewSummary", mSvc.summary(productId));
            model.addAttribute("productSpecs", mSvc.getOrSyncSpecs(productId));
        }
        model.addAttribute("redisCacheHit", cacheHit);
        model.addAttribute("product", card);
        return "catalog/detail";
    }

    @GetMapping("/api/products")
    @ResponseBody
    public Map<String, Object> apiList(@RequestParam(defaultValue = "") String keyword,
                                       @RequestParam(name = "category_id", required = false) String category,
                                       @RequestParam(name = "min_price_vnd", required = false) BigDecimal min,
                                       @RequestParam(name = "max_price_vnd", required = false) BigDecimal max,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        var result = catalog.list(filter(keyword, category, min, max, page, size));
        if (result.generation_id() == null) {
            throw new CatalogRequestException(503, "CATALOG_NOT_READY", "Danh mục sản phẩm đang được chuẩn bị, chưa có bản công bố.");
        }
        return ApiResponses.success(result);
    }

    @GetMapping("/api/products/{productId}")
    @ResponseBody
    public Map<String, Object> apiDetail(@PathVariable String productId) {
        return ApiResponses.success(catalog.detail(productId));
    }

    @ExceptionHandler({CatalogRequestException.class, MethodArgumentTypeMismatchException.class, DataAccessException.class})
    public Object error(Exception exception, HttpServletRequest request, Model model) {
        int status = 503;
        String code = "CATALOG_UNAVAILABLE", message = "Chưa thể tải danh mục sản phẩm. Vui lòng thử lại sau.";
        if (exception instanceof CatalogRequestException e) {
            status = e.status();
            code = e.code();
            message = e.getMessage();
        } else if (exception instanceof MethodArgumentTypeMismatchException) {
            status = 400;
            code = "INVALID_FILTER";
            message = "Kiểu dữ liệu bộ lọc không hợp lệ.";
        }
        if (ApiResponses.isApi(request)) {
            return ResponseEntity.status(status).body(ApiResponses.error(code, message));
        }
        model.addAttribute("message", message);
        model.addAttribute("status", status);
        return new org.springframework.web.servlet.ModelAndView("catalog/error", model.asMap(),
                org.springframework.http.HttpStatus.valueOf(status));
    }

    private CatalogReadService.Card toCard(ProductSearchDocument d) {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("brand", d.brand());
        attrs.put("color", d.color());
        attrs.put("material", d.material());
        return new CatalogReadService.Card(
                d.productId(),
                d.title(),
                d.categoryId(),
                d.categoryPath(),
                d.description(),
                Collections.unmodifiableMap(attrs),
                d.imageUrl(),
                d.imageUrl() == null ? List.of() : List.of(d.imageUrl()),
                d.priceVnd() == null ? null : d.priceVnd().toString(),
                "USD_DERIVED",
                null,
                "elasticsearch",
                d.availability(),
                null);
    }
}
