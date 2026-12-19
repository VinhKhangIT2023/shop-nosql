package thesis.webplatform.nosql.mongo;

import java.time.Instant;
import java.util.*;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import thesis.webplatform.account.Account;
import thesis.webplatform.account.AccountPrincipal;
import thesis.webplatform.catalog.CatalogRequestException;
import thesis.webplatform.catalog.CatalogSourceReader;
import thesis.webplatform.nosql.search.ProductSearchService;

@Service
public class MongoReviewService {
    private static final Logger log = LoggerFactory.getLogger(MongoReviewService.class);

    public record ReviewSummary(double averageRating, long totalReviews, Map<Integer, Long> distribution) {}
    public record ReviewPage(ReviewSummary summary, List<ProductReviewDocument> items, long total, int page, int size) {}
    public record CreateReviewInput(int rating, String title, String comment, List<String> pros, List<String> cons, List<String> tags, List<String> imageUrls) {}
    public record TopReviewedProduct(String productId, long reviewCount, double averageRating) {}
    public record MongoAdminStats(boolean connected, long totalReviews, long totalQuestions, long totalSpecs, double overallAverageRating, List<TopReviewedProduct> topReviewed) {}

    private final MongoTemplate mongo;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final ObjectProvider<ProductSearchService> searchService;

    public MongoReviewService(MongoTemplate mongo, JdbcTemplate jdbc, ObjectMapper json, ObjectProvider<ProductSearchService> searchService) {
        this.mongo = mongo;
        this.jdbc = jdbc;
        this.json = json;
        this.searchService = searchService;
    }

    public ReviewSummary summary(String productId) {
        Map<Integer, Long> dist = new LinkedHashMap<>();
        for (int star = 5; star >= 1; star--) {
            dist.put(star, 0L);
        }
        try {
            Aggregation agg = Aggregation.newAggregation(
                    Aggregation.match(Criteria.where("productId").is(productId)),
                    Aggregation.group("rating").count().as("count")
            );
            var results = mongo.aggregate(agg, "product_reviews", Document.class).getMappedResults();
            long total = 0;
            long weighted = 0;
            for (Document doc : results) {
                Integer star = doc.getInteger("_id");
                Number countNum = (Number) doc.get("count");
                long cnt = countNum == null ? 0L : countNum.longValue();
                if (star != null && star >= 1 && star <= 5) {
                    dist.put(star, cnt);
                    total += cnt;
                    weighted += star * cnt;
                }
            }
            double avg = total == 0 ? 0.0 : Math.round((weighted * 10.0) / total) / 10.0;
            return new ReviewSummary(avg, total, dist);
        } catch (Exception ex) {
            log.warn("MongoDB summary unavailable for {}: {}", productId, ex.getMessage());
            return new ReviewSummary(0.0, 0L, dist);
        }
    }

    public ReviewPage listReviews(String productId, Integer rating, Boolean verifiedOnly, String sort, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 50);
        ReviewSummary sum = summary(productId);
        try {
            Criteria criteria = Criteria.where("productId").is(productId);
            if (rating != null && rating >= 1 && rating <= 5) {
                criteria = criteria.and("rating").is(rating);
            }
            if (Boolean.TRUE.equals(verifiedOnly)) {
                criteria = criteria.and("verifiedPurchase").is(true);
            }
            Sort sortSpec = switch (sort == null ? "newest" : sort) {
                case "helpful" -> Sort.by(Sort.Order.desc("helpfulCount"), Sort.Order.desc("createdAt"));
                case "rating_desc" -> Sort.by(Sort.Order.desc("rating"), Sort.Order.desc("createdAt"));
                case "rating_asc" -> Sort.by(Sort.Order.asc("rating"), Sort.Order.desc("createdAt"));
                default -> Sort.by(Sort.Order.desc("createdAt"));
            };
            Query countQuery = new Query(criteria);
            long total = mongo.count(countQuery, ProductReviewDocument.class);
            Query query = new Query(criteria).with(sortSpec).skip((long) safePage * safeSize).limit(safeSize);
            List<ProductReviewDocument> items = mongo.find(query, ProductReviewDocument.class);
            return new ReviewPage(sum, items, total, safePage, safeSize);
        } catch (Exception ex) {
            log.warn("MongoDB listReviews unavailable: {}", ex.getMessage());
            return new ReviewPage(sum, List.of(), 0L, safePage, safeSize);
        }
    }

    public ProductReviewDocument createReview(AccountPrincipal actor, String productId, CreateReviewInput input) {
        requireActor(actor);
        validateProductExists(productId);
        validateReviewInput(input);

        String displayName = resolveDisplayName(actor.id(), actor.getUsername());
        boolean verified = hasPurchasedProduct(actor.id(), productId);

        ProductReviewDocument doc = new ProductReviewDocument();
        doc.setProductId(productId);
        doc.setAccountId(actor.id());
        doc.setAuthorName(displayName);
        doc.setRating(input.rating());
        doc.setTitle(input.title().strip());
        doc.setComment(input.comment().strip());
        doc.setPros(cleanList(input.pros(), 5, 120));
        doc.setCons(cleanList(input.cons(), 5, 120));
        doc.setTags(cleanList(input.tags(), 8, 40));
        doc.setImageUrls(cleanImageUrls(input.imageUrls()));
        doc.setVerifiedPurchase(verified);
        doc.setHelpfulCount(0);
        Instant now = Instant.now();
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);

        ProductReviewDocument saved = mongo.insert(doc);
        syncProductRatingToSearch(productId);
        return saved;
    }

    public ProductReviewDocument updateReview(AccountPrincipal actor, String reviewId, CreateReviewInput input) {
        requireActor(actor);
        validateReviewInput(input);
        ProductReviewDocument existing = mongo.findById(reviewId, ProductReviewDocument.class);
        if (existing == null) {
            throw new CatalogRequestException(404, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá.");
        }
        if (!Objects.equals(existing.getAccountId(), actor.id()) && actor.role() != Account.Role.ADMIN) {
            throw new CatalogRequestException(403, "FORBIDDEN", "Bạn không có quyền sửa đánh giá này.");
        }
        existing.setRating(input.rating());
        existing.setTitle(input.title().strip());
        existing.setComment(input.comment().strip());
        existing.setPros(cleanList(input.pros(), 5, 120));
        existing.setCons(cleanList(input.cons(), 5, 120));
        existing.setTags(cleanList(input.tags(), 8, 40));
        existing.setImageUrls(cleanImageUrls(input.imageUrls()));
        existing.setUpdatedAt(Instant.now());
        ProductReviewDocument saved = mongo.save(existing);
        syncProductRatingToSearch(existing.getProductId());
        return saved;
    }

    public void deleteReview(AccountPrincipal actor, String reviewId) {
        requireActor(actor);
        ProductReviewDocument existing = mongo.findById(reviewId, ProductReviewDocument.class);
        if (existing == null) {
            throw new CatalogRequestException(404, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá.");
        }
        if (!Objects.equals(existing.getAccountId(), actor.id()) && actor.role() != Account.Role.ADMIN) {
            throw new CatalogRequestException(403, "FORBIDDEN", "Bạn không có quyền xóa đánh giá này.");
        }
        mongo.remove(existing);
        syncProductRatingToSearch(existing.getProductId());
    }

    public ProductReviewDocument toggleHelpful(AccountPrincipal actor, String reviewId) {
        requireActor(actor);
        ProductReviewDocument existing = mongo.findById(reviewId, ProductReviewDocument.class);
        if (existing == null) {
            throw new CatalogRequestException(404, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá.");
        }
        Set<Long> voters = existing.getHelpfulVoterIds();
        if (!voters.add(actor.id())) {
            voters.remove(actor.id());
        }
        existing.setHelpfulCount(voters.size());
        return mongo.save(existing);
    }

    public List<ProductQuestionDocument> listQuestions(String productId) {
        try {
            Query query = new Query(Criteria.where("productId").is(productId))
                    .with(Sort.by(Sort.Order.desc("createdAt")))
                    .limit(20);
            return mongo.find(query, ProductQuestionDocument.class);
        } catch (Exception ex) {
            log.warn("MongoDB listQuestions unavailable: {}", ex.getMessage());
            return List.of();
        }
    }

    public ProductQuestionDocument askQuestion(AccountPrincipal actor, String productId, String content) {
        requireActor(actor);
        validateProductExists(productId);
        String clean = content == null ? "" : content.strip();
        if (clean.length() < 5 || clean.length() > 600) {
            throw new CatalogRequestException(422, "INVALID_QUESTION", "Câu hỏi cần từ 5 đến 600 ký tự.");
        }
        ProductQuestionDocument q = new ProductQuestionDocument();
        q.setProductId(productId);
        q.setAccountId(actor.id());
        q.setAuthorName(resolveDisplayName(actor.id(), actor.getUsername()));
        q.setQuestion(clean);
        q.setCreatedAt(Instant.now());
        return mongo.insert(q);
    }

    public ProductQuestionDocument answerQuestion(AccountPrincipal actor, String questionId, String content) {
        requireActor(actor);
        String clean = content == null ? "" : content.strip();
        if (clean.length() < 2 || clean.length() > 800) {
            throw new CatalogRequestException(422, "INVALID_ANSWER", "Câu trả lời cần từ 2 đến 800 ký tự.");
        }
        ProductQuestionDocument existing = mongo.findById(questionId, ProductQuestionDocument.class);
        if (existing == null) {
            throw new CatalogRequestException(404, "QUESTION_NOT_FOUND", "Không tìm thấy câu hỏi.");
        }
        var entry = new ProductQuestionDocument.AnswerEntry(
                UUID.randomUUID().toString(),
                actor.id(),
                resolveDisplayName(actor.id(), actor.getUsername()),
                actor.role() == Account.Role.ADMIN ? "ADMIN" : "MEMBER",
                clean,
                Instant.now());
        mongo.updateFirst(
                Query.query(Criteria.where("_id").is(questionId)),
                new Update().push("answers", entry),
                ProductQuestionDocument.class);
        return mongo.findById(questionId, ProductQuestionDocument.class);
    }

    public ProductSpecDocument getOrSyncSpecs(String productId) {
        try {
            ProductSpecDocument existing = mongo.findById(productId, ProductSpecDocument.class);
            if (existing != null) {
                return existing;
            }
            var rows = jdbc.queryForList(
                    "SELECT r.attributes, c.normalized_path FROM products p "
                            + "JOIN product_revisions r ON r.id=p.desired_revision_id "
                            + "JOIN categories c ON c.id=r.category_id "
                            + "WHERE p.product_id=?",
                    productId);
            if (rows.isEmpty()) {
                return null;
            }
            String attrJson = (String) rows.get(0).get("attributes");
            String categoryPath = (String) rows.get(0).get("normalized_path");
            ProductSpecDocument specDoc = buildSpecFromAttributes(productId, categoryPath, attrJson);
            return mongo.save(specDoc);
        } catch (Exception ex) {
            log.warn("MongoDB getOrSyncSpecs unavailable for {}: {}", productId, ex.getMessage());
            return null;
        }
    }

    public ProductSpecDocument buildSpecFromAttributes(String productId, String categoryPath, String attrJson) {
        ProductSpecDocument doc = new ProductSpecDocument();
        doc.setProductId(productId);
        doc.setCategoryPath(categoryPath);
        doc.setUpdatedAt(Instant.now());

        Map<String, Object> specs = new LinkedHashMap<>();
        List<String> highlights = new ArrayList<>();
        List<String> tags = new ArrayList<>();

        if (attrJson != null && !attrJson.isBlank()) {
            try {
                JsonNode root = json.readTree(attrJson);
                String brand = textOrNull(root, "brand");
                doc.setBrand(brand);
                if (brand != null) tags.add(brand);

                for (String field : List.of("material", "color_raw", "color", "style", "product_dimensions_raw", "size_raw")) {
                    String val = textOrNull(root, field);
                    if (val != null) {
                        specs.put(field, val);
                        if ("material".equals(field) || "style".equals(field)) {
                            tags.add(val);
                        }
                    }
                }
                String features = textOrNull(root, "features");
                if (features != null) {
                    for (String part : features.split("\\||;|\\n")) {
                        String trimmed = part.strip();
                        if (!trimmed.isEmpty() && highlights.size() < 6) {
                            highlights.add(trimmed);
                        }
                    }
                }
                String detailsRaw = textOrNull(root, "details_json");
                if (detailsRaw != null && detailsRaw.startsWith("{")) {
                    JsonNode details = json.readTree(detailsRaw);
                    var it = details.properties().iterator();
                    while (it.hasNext() && specs.size() < 16) {
                        var entry = it.next();
                        if (!entry.getValue().isNull() && !entry.getValue().asString("").isBlank()) {
                            specs.put(entry.getKey(), entry.getValue().asString(""));
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        doc.setSpecs(specs);
        doc.setHighlights(highlights);
        doc.setTags(tags.stream().distinct().limit(8).toList());
        return doc;
    }

    public MongoAdminStats adminStats() {
        try {
            long reviews = mongo.count(new Query(), ProductReviewDocument.class);
            long questions = mongo.count(new Query(), ProductQuestionDocument.class);
            long specs = mongo.count(new Query(), ProductSpecDocument.class);

            Aggregation avgAgg = Aggregation.newAggregation(
                    Aggregation.group().avg("rating").as("avg")
            );
            var avgRes = mongo.aggregate(avgAgg, "product_reviews", Document.class).getUniqueMappedResult();
            double overallAvg = avgRes != null && avgRes.get("avg") instanceof Number n
                    ? Math.round(n.doubleValue() * 100.0) / 100.0
                    : 0.0;

            Aggregation topAgg = Aggregation.newAggregation(
                    Aggregation.group("productId").count().as("reviewCount").avg("rating").as("avgRating"),
                    Aggregation.sort(Sort.by(Sort.Order.desc("reviewCount"), Sort.Order.desc("avgRating"))),
                    Aggregation.limit(5)
            );
            var topDocs = mongo.aggregate(topAgg, "product_reviews", Document.class).getMappedResults();
            List<TopReviewedProduct> top = new ArrayList<>();
            for (Document d : topDocs) {
                String pid = d.getString("_id");
                long cnt = d.get("reviewCount") instanceof Number n ? n.longValue() : 0L;
                double avg = d.get("avgRating") instanceof Number n ? Math.round(n.doubleValue() * 10.0) / 10.0 : 0.0;
                top.add(new TopReviewedProduct(pid, cnt, avg));
            }
            return new MongoAdminStats(true, reviews, questions, specs, overallAvg, top);
        } catch (Exception ex) {
            log.warn("MongoDB adminStats unavailable: {}", ex.getMessage());
            return new MongoAdminStats(false, 0, 0, 0, 0.0, List.of());
        }
    }

    private void syncProductRatingToSearch(String productId) {
        var es = searchService.getIfAvailable();
        if (es != null) {
            ReviewSummary s = summary(productId);
            es.updateRating(productId, s.averageRating(), (int) s.totalReviews());
        }
    }

    private static void requireActor(AccountPrincipal actor) {
        if (actor == null) {
            throw new CatalogRequestException(401, "AUTHENTICATION_REQUIRED", "Vui lòng đăng nhập để thực hiện.");
        }
    }

    private void validateProductExists(String productId) {
        if (productId == null || !productId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new CatalogRequestException(404, "PRODUCT_NOT_FOUND", "Mã sản phẩm không hợp lệ.");
        }
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE product_id=? AND immediate_disabled=FALSE", Long.class, productId);
        if (count == null || count == 0) {
            throw new CatalogRequestException(404, "PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm.");
        }
    }

    private static void validateReviewInput(CreateReviewInput input) {
        if (input == null || input.rating() < 1 || input.rating() > 5) {
            throw new CatalogRequestException(422, "INVALID_RATING", "Số sao đánh giá phải từ 1 đến 5.");
        }
        String title = input.title() == null ? "" : input.title().strip();
        String comment = input.comment() == null ? "" : input.comment().strip();
        if (title.length() < 3 || title.length() > 150) {
            throw new CatalogRequestException(422, "INVALID_TITLE", "Tiêu đề đánh giá cần từ 3 đến 150 ký tự.");
        }
        if (comment.length() < 5 || comment.length() > 2000) {
            throw new CatalogRequestException(422, "INVALID_COMMENT", "Nội dung đánh giá cần từ 5 đến 2000 ký tự.");
        }
    }

    private String resolveDisplayName(Long accountId, String fallback) {
        var names = jdbc.queryForList("SELECT display_name FROM accounts WHERE id=?", String.class, accountId);
        return names.isEmpty() ? fallback : names.get(0);
    }

    private boolean hasPurchasedProduct(Long accountId, String productId) {
        Long cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM orders o JOIN order_items oi ON oi.order_id=o.id "
                        + "WHERE o.account_id=? AND oi.product_public_id=? AND o.payment_state='SUCCEEDED'",
                Long.class, accountId, productId);
        return cnt != null && cnt > 0;
    }

    private static List<String> cleanList(List<String> raw, int maxItems, int maxLen) {
        if (raw == null) return List.of();
        return raw.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(s -> !s.isEmpty() && s.length() <= maxLen)
                .distinct()
                .limit(maxItems)
                .toList();
    }

    private static List<String> cleanImageUrls(List<String> raw) {
        if (raw == null) return List.of();
        return raw.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(u -> CatalogSourceReader.safeHttps(u)
                        || u.matches("/api/reviews/images/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)"))
                .distinct()
                .limit(4)
                .toList();
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return null;
        String v = child.asString("").strip();
        return v.isEmpty() ? null : v;
    }
}
