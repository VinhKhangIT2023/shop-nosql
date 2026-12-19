package thesis.webplatform.nosql.search;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import thesis.webplatform.catalog.standalone.CatalogLocalPublishedEvent;
import thesis.webplatform.nosql.mongo.MongoReviewService;

@Service
public class ProductSearchService {
    private static final Logger log = LoggerFactory.getLogger(ProductSearchService.class);
    public static final String INDEX_NAME = "products";

    public record FacetCount(String key, long count) {}
    public record SearchResponseDto(
            String engine,
            long tookMs,
            long total,
            int page,
            int size,
            List<ProductSearchDocument> items,
            List<FacetCount> brands,
            List<FacetCount> categories) {}
    public record EsAdminStats(boolean connected, String clusterStatus, long indexedDocs) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String baseUrl;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final ObjectProvider<MongoReviewService> mongoReviews;

    public ProductSearchService(@Value("${spring.elasticsearch.uris:http://127.0.0.1:9200}") String esUri,
                                JdbcTemplate jdbc, ObjectMapper json,
                                ObjectProvider<MongoReviewService> mongoReviews) {
        this.baseUrl = esUri.endsWith("/") ? esUri.substring(0, esUri.length() - 1) : esUri;
        this.jdbc = jdbc;
        this.json = json;
        this.mongoReviews = mongoReviews;
    }

    public void ensureIndexExists() {
        try {
            HttpResponse<String> head = send("HEAD", "/" + INDEX_NAME, null, "application/json");
            if (head.statusCode() == 200) {
                return;
            }
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("productId", Map.of("type", "keyword"));
            props.put("title", Map.of("type", "text", "fields", Map.of("keyword", Map.of("type", "keyword", "ignore_above", 256))));
            props.put("description", Map.of("type", "text"));
            props.put("categoryId", Map.of("type", "keyword"));
            props.put("categoryPath", Map.of("type", "text", "fields", Map.of("keyword", Map.of("type", "keyword", "ignore_above", 512))));
            props.put("mainCategory", Map.of("type", "keyword"));
            props.put("brand", Map.of("type", "text", "fields", Map.of("keyword", Map.of("type", "keyword", "ignore_above", 256))));
            props.put("color", Map.of("type", "keyword"));
            props.put("material", Map.of("type", "keyword"));
            props.put("priceVnd", Map.of("type", "long"));
            props.put("availability", Map.of("type", "keyword"));
            props.put("imageUrl", Map.of("type", "keyword", "index", false));
            props.put("attributesText", Map.of("type", "text"));
            props.put("avgRating", Map.of("type", "double"));
            props.put("reviewCount", Map.of("type", "integer"));
            props.put("updatedAt", Map.of("type", "date"));

            Map<String, Object> body = Map.of("mappings", Map.of("properties", props));
            HttpResponse<String> created = send("PUT", "/" + INDEX_NAME, json.writeValueAsString(body), "application/json");
            if (created.statusCode() >= 200 && created.statusCode() < 300) {
                log.info("Created Elasticsearch index '{}'", INDEX_NAME);
            } else {
                log.warn("Elasticsearch create index status {}: {}", created.statusCode(), created.body());
            }
        } catch (Exception ex) {
            log.warn("Elasticsearch ensureIndexExists skipped: {}", ex.getMessage());
        }
    }

    public long reindexIfEmpty() {
        try {
            ensureIndexExists();
            HttpResponse<String> res = send("GET", "/" + INDEX_NAME + "/_count", null, "application/json");
            if (res.statusCode() == 200) {
                long count = json.readTree(res.body()).path("count").asLong(0);
                if (count > 0) return count;
            }
            return reindexAll();
        } catch (Exception ex) {
            log.warn("Elasticsearch reindexIfEmpty skipped: {}", ex.getMessage());
            return 0;
        }
    }

    public long reindexAll() {
        try {
            ensureIndexExists();
            Long activeGen = jdbc.queryForObject("SELECT active_generation_id FROM publication_control WHERE id=1", Long.class);
            if (activeGen == null) {
                return 0;
            }
            var docs = loadDocuments(activeGen, null);
            int batchSize = 500;
            for (int i = 0; i < docs.size(); i += batchSize) {
                List<ProductSearchDocument> batch = docs.subList(i, Math.min(i + batchSize, docs.size()));
                StringBuilder ndjson = new StringBuilder();
                for (ProductSearchDocument doc : batch) {
                    ndjson.append(json.writeValueAsString(Map.of("index", Map.of("_index", INDEX_NAME, "_id", doc.productId())))).append('\n');
                    ndjson.append(json.writeValueAsString(doc)).append('\n');
                }
                HttpResponse<String> res = send("POST", "/_bulk", ndjson.toString(), "application/x-ndjson");
                if (res.statusCode() >= 300) {
                    log.warn("Elasticsearch bulk batch status {}: {}", res.statusCode(), res.body());
                }
            }
            send("POST", "/" + INDEX_NAME + "/_refresh", null, "application/json");
            log.info("Indexed {} products into Elasticsearch '{}'", docs.size(), INDEX_NAME);
            return docs.size();
        } catch (Exception ex) {
            log.warn("Elasticsearch reindexAll failed: {}", ex.getMessage());
            return 0;
        }
    }

    public void upsertSingleProduct(String productId) {
        if (productId == null) return;
        try {
            ensureIndexExists();
            Long activeGen = jdbc.queryForObject("SELECT active_generation_id FROM publication_control WHERE id=1", Long.class);
            if (activeGen == null) return;
            var rows = loadDocuments(activeGen, productId);
            String encoded = URLEncoder.encode(productId, StandardCharsets.UTF_8);
            if (rows.isEmpty()) {
                send("DELETE", "/" + INDEX_NAME + "/_doc/" + encoded, null, "application/json");
            } else {
                send("PUT", "/" + INDEX_NAME + "/_doc/" + encoded + "?refresh=true", json.writeValueAsString(rows.get(0)), "application/json");
            }
        } catch (Exception ex) {
            log.debug("Elasticsearch upsertSingleProduct skipped for {}: {}", productId, ex.getMessage());
        }
    }

    public void updateRating(String productId, double avgRating, int reviewCount) {
        try {
            String encoded = URLEncoder.encode(productId, StandardCharsets.UTF_8);
            String body = json.writeValueAsString(Map.of("doc", Map.of(
                    "avgRating", avgRating,
                    "reviewCount", reviewCount,
                    "updatedAt", Instant.now().toString())));
            send("POST", "/" + INDEX_NAME + "/_update/" + encoded + "?refresh=true", body, "application/json");
        } catch (Exception ex) {
            log.debug("Elasticsearch updateRating skipped for {}: {}", productId, ex.getMessage());
        }
    }

    @EventListener
    public void onCatalogPublished(CatalogLocalPublishedEvent event) {
        if (event.fullCatalog() || event.productId() == null) {
            reindexAll();
        } else {
            upsertSingleProduct(event.productId());
        }
    }

    public Optional<SearchResponseDto> search(String keyword, String categoryId, String brand,
                                              BigDecimal minPrice, BigDecimal maxPrice,
                                              String sort, int page, int size) {
        try {
            int safePage = Math.max(0, page);
            int safeSize = Math.min(Math.max(1, size), 100);

            Map<String, Object> bool = new LinkedHashMap<>();
            List<Object> must = new ArrayList<>();
            List<Object> filter = new ArrayList<>();

            boolean hasKeyword = keyword != null && !keyword.isBlank();
            if (hasKeyword) {
                must.add(Map.of("multi_match", Map.of(
                        "query", keyword.strip(),
                        "fields", List.of("title^3", "brand^2", "categoryPath", "description", "attributesText"),
                        "fuzziness", "AUTO",
                        "operator", "and")));
            }
            if (categoryId != null && !categoryId.isBlank()) {
                filter.add(Map.of("term", Map.of("categoryId", categoryId)));
            }
            if (brand != null && !brand.isBlank()) {
                filter.add(Map.of("term", Map.of("brand.keyword", brand.strip())));
            }
            if (minPrice != null || maxPrice != null) {
                Map<String, Object> range = new LinkedHashMap<>();
                if (minPrice != null) range.put("gte", minPrice.longValue());
                if (maxPrice != null) range.put("lte", maxPrice.longValue());
                filter.add(Map.of("range", Map.of("priceVnd", range)));
            }

            if (!must.isEmpty()) bool.put("must", must);
            if (!filter.isEmpty()) bool.put("filter", filter);

            Map<String, Object> query = bool.isEmpty() ? Map.of("match_all", Map.of()) : Map.of("bool", bool);

            List<Object> sortList = new ArrayList<>();
            switch (sort == null ? "relevance" : sort) {
                case "price_asc" -> sortList.add(Map.of("priceVnd", Map.of("order", "asc", "missing", "_last")));
                case "price_desc" -> sortList.add(Map.of("priceVnd", Map.of("order", "desc", "missing", "_last")));
                case "rating_desc" -> sortList.add(Map.of("avgRating", Map.of("order", "desc")));
                default -> { if (hasKeyword) sortList.add(Map.of("_score", Map.of("order", "desc"))); }
            }
            sortList.add(Map.of("productId", Map.of("order", "asc")));

            Map<String, Object> reqBody = new LinkedHashMap<>();
            reqBody.put("query", query);
            reqBody.put("from", safePage * safeSize);
            reqBody.put("size", safeSize);
            reqBody.put("sort", sortList);
            reqBody.put("aggs", Map.of(
                    "brands", Map.of("terms", Map.of("field", "brand.keyword", "size", 15)),
                    "main_categories", Map.of("terms", Map.of("field", "mainCategory", "size", 15))));

            HttpResponse<String> res = send("POST", "/" + INDEX_NAME + "/_search", json.writeValueAsString(reqBody), "application/json");
            if (res.statusCode() != 200) {
                return Optional.empty();
            }

            JsonNode root = json.readTree(res.body());
            long tookMs = root.path("took").asLong(0);
            long total = root.path("hits").path("total").path("value").asLong(0);
            List<ProductSearchDocument> items = new ArrayList<>();
            for (JsonNode hit : root.path("hits").path("hits")) {
                JsonNode src = hit.path("_source");
                if (!src.isMissingNode()) {
                    items.add(json.treeToValue(src, ProductSearchDocument.class));
                }
            }
            List<FacetCount> brandFacets = extractBuckets(root.path("aggregations").path("brands"));
            List<FacetCount> catFacets = extractBuckets(root.path("aggregations").path("main_categories"));
            return Optional.of(new SearchResponseDto("elasticsearch", tookMs, total, safePage, safeSize, items, brandFacets, catFacets));
        } catch (Exception ex) {
            log.debug("Elasticsearch search fallback triggered: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    public List<Map<String, String>> suggest(String prefix) {
        if (prefix == null || prefix.strip().length() < 2) {
            return List.of();
        }
        try {
            Map<String, Object> reqBody = Map.of(
                    "size", 8,
                    "query", Map.of("multi_match", Map.of(
                            "query", prefix.strip(),
                            "fields", List.of("title^3", "brand^2", "categoryPath"),
                            "fuzziness", "AUTO")));
            HttpResponse<String> res = send("POST", "/" + INDEX_NAME + "/_search", json.writeValueAsString(reqBody), "application/json");
            if (res.statusCode() != 200) return List.of();

            JsonNode root = json.readTree(res.body());
            List<Map<String, String>> out = new ArrayList<>();
            for (JsonNode hit : root.path("hits").path("hits")) {
                JsonNode src = hit.path("_source");
                out.add(Map.of(
                        "productId", src.path("productId").asString(""),
                        "title", src.path("title").asString(""),
                        "brand", src.path("brand").asString(""),
                        "priceVnd", src.path("priceVnd").isNull() || src.path("priceVnd").isMissingNode() ? "" : src.path("priceVnd").asString("")));
            }
            return out;
        } catch (Exception ex) {
            return List.of();
        }
    }

    public EsAdminStats adminStats() {
        try {
            HttpResponse<String> health = send("GET", "/_cluster/health", null, "application/json");
            if (health.statusCode() != 200) {
                return new EsAdminStats(false, "DOWN", 0L);
            }
            String status = json.readTree(health.body()).path("status").asString("unknown");
            HttpResponse<String> cnt = send("GET", "/" + INDEX_NAME + "/_count", null, "application/json");
            long count = cnt.statusCode() == 200 ? json.readTree(cnt.body()).path("count").asLong(0) : 0L;
            return new EsAdminStats(true, status, count);
        } catch (Exception ex) {
            log.warn("Elasticsearch adminStats unavailable: {}", ex.getMessage());
            return new EsAdminStats(false, "DOWN", 0L);
        }
    }

    private HttpResponse<String> send(String method, String path, String body, String contentType) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json");
        if (body != null) {
            builder.header("Content-Type", contentType)
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private List<ProductSearchDocument> loadDocuments(long activeGen, String singleProductId) {
        String sql = "SELECT p.product_id, r.title, r.description, c.public_id AS category_id, "
                + "c.normalized_path, r.attributes, gp.effective_price_vnd, gp.sellable, "
                + "(i.on_hand - i.reserved) AS stock_available, "
                + "(SELECT pm.external_https_url FROM product_media pm WHERE pm.revision_id=r.id AND pm.external_https_url IS NOT NULL ORDER BY pm.position LIMIT 1) AS ext_img, "
                + "(SELECT ma.public_id FROM product_media pm JOIN media_assets ma ON ma.id=pm.asset_id WHERE pm.revision_id=r.id AND ma.state='AVAILABLE' ORDER BY pm.position LIMIT 1) AS asset_img "
                + "FROM generation_products gp "
                + "JOIN products p ON p.id=gp.product_id "
                + "JOIN product_revisions r ON r.id=gp.revision_id "
                + "JOIN categories c ON c.id=r.category_id "
                + "LEFT JOIN inventory i ON i.product_id=p.id "
                + "WHERE gp.generation_id=? AND p.immediate_disabled=FALSE AND c.state='ACTIVE'"
                + (singleProductId != null ? " AND p.product_id=?" : "");

        Object[] params = singleProductId != null ? new Object[]{activeGen, singleProductId} : new Object[]{activeGen};
        var reviewSvc = mongoReviews.getIfAvailable();

        return jdbc.query(sql, (rs, rowNum) -> {
            String pid = rs.getString("product_id");
            String title = rs.getString("title");
            String desc = rs.getString("description");
            String catId = rs.getString("category_id");
            String catPath = rs.getString("normalized_path");
            String mainCat = catPath != null && catPath.contains(" > ") ? catPath.split(" > ", 2)[0] : catPath;

            String brand = null, color = null, material = null;
            List<String> attrText = new ArrayList<>();
            try {
                JsonNode attrs = json.readTree(rs.getString("attributes"));
                brand = textOrNull(attrs, "brand");
                color = textOrNull(attrs, "color_raw");
                if (color == null) color = textOrNull(attrs, "color");
                material = textOrNull(attrs, "material");
                for (String f : List.of("brand", "color_raw", "material", "style", "features")) {
                    String v = textOrNull(attrs, f);
                    if (v != null) attrText.add(v);
                }
            } catch (Exception ignored) {}

            BigDecimal price = rs.getBigDecimal("effective_price_vnd");
            Long priceVnd = price == null ? null : price.longValue();
            boolean sellable = rs.getBoolean("sellable");
            long stockAvail = rs.getObject("stock_available") == null ? 0L : rs.getLong("stock_available");
            String availability = priceVnd == null ? "PRICE_UNAVAILABLE" : !sellable ? "UNAVAILABLE" : stockAvail <= 0 ? "OUT_OF_STOCK" : "AVAILABLE";

            String extImg = rs.getString("ext_img");
            String assetImg = rs.getString("asset_img");
            String imageUrl = extImg != null ? extImg : (assetImg != null ? "/media/" + assetImg : null);

            double avgRating = 0.0;
            int reviewCount = 0;
            if (singleProductId != null && reviewSvc != null) {
                var s = reviewSvc.summary(pid);
                avgRating = s.averageRating();
                reviewCount = (int) s.totalReviews();
            }

            return new ProductSearchDocument(pid, title, desc, catId, catPath, mainCat, brand, color, material,
                    priceVnd, availability, imageUrl, attrText, avgRating, reviewCount, Instant.now());
        }, params);
    }

    private static List<FacetCount> extractBuckets(JsonNode aggNode) {
        List<FacetCount> list = new ArrayList<>();
        for (JsonNode b : aggNode.path("buckets")) {
            list.add(new FacetCount(b.path("key").asString(""), b.path("doc_count").asLong(0)));
        }
        return list;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return null;
        String v = child.asString("").strip();
        return v.isEmpty() ? null : v;
    }
}
