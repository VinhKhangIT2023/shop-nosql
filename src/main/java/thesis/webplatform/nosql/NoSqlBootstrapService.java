package thesis.webplatform.nosql;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import thesis.webplatform.nosql.mongo.*;
import thesis.webplatform.nosql.redis.RedisNoSqlService;
import thesis.webplatform.nosql.search.ProductSearchService;

/**
 * Seeds initial MongoDB documents, Redis leaderboards/TTL keys, and Elasticsearch product index
 * after MySQL catalog bootstrap finishes.
 */
@Service
@Order(20)
@ConditionalOnProperty(name = "thesis.catalog.bootstrap-on-startup", havingValue = "true")
public class NoSqlBootstrapService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(NoSqlBootstrapService.class);

    private final JdbcTemplate jdbc;
    private final MongoTemplate mongo;
    private final MongoReviewService mongoReviews;
    private final RedisNoSqlService redis;
    private final ProductSearchService search;

    public NoSqlBootstrapService(JdbcTemplate jdbc, MongoTemplate mongo, MongoReviewService mongoReviews,
                                 RedisNoSqlService redis, ProductSearchService search) {
        this.jdbc = jdbc;
        this.mongo = mongo;
        this.mongoReviews = mongoReviews;
        this.redis = redis;
        this.search = search;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            long indexed = search.reindexIfEmpty();
            log.info("Elasticsearch product index ready ({} docs)", indexed);
        } catch (Exception ex) {
            log.warn("Elasticsearch bootstrap skipped: {}", ex.getMessage());
        }

        try {
            seedMongoIfEmpty();
        } catch (Exception ex) {
            log.warn("MongoDB bootstrap skipped: {}", ex.getMessage());
        }

        try {
            seedRedisIfEmpty();
        } catch (Exception ex) {
            log.warn("Redis bootstrap skipped: {}", ex.getMessage());
        }
    }

    private void seedMongoIfEmpty() {
        long existingReviews = mongo.count(new Query(), ProductReviewDocument.class);
        if (existingReviews > 0) {
            return;
        }
        var sampleProducts = jdbc.queryForList(
                "SELECT p.product_id, r.title, r.attributes, c.normalized_path "
                        + "FROM products p JOIN product_revisions r ON r.id=p.desired_revision_id "
                        + "JOIN categories c ON c.id=r.category_id "
                        + "WHERE p.immediate_disabled=FALSE ORDER BY p.id LIMIT 10");
        if (sampleProducts.isEmpty()) {
            return;
        }

        List<String> authors = List.of("Nguyễn Văn An", "Trần Minh Tuấn", "Lê Thị Hồng", "Phạm Quốc Bảo");
        List<String> titles = List.of(
                "Sản phẩm chất lượng rất tốt, đúng mô tả",
                "Thiết kế đẹp, đóng gói cẩn thận",
                "Đáng giá tiền, sử dụng hằng ngày rất ổn",
                "Giao hàng nhanh, chất liệu chắc chắn");
        List<String> comments = List.of(
                "Mình mua dùng cho gia đình thấy rất tiện lợi, chất liệu bền và dễ vệ sinh.",
                "Hoàn thiện tốt trong tầm giá, màu sắc hài hòa với không gian bếp.",
                "Đã dùng được 2 tuần, hoạt động ổn định, kích thước vừa vặn như thông số.",
                "Sản phẩm gọn gàng, chắc chắn. Sẽ ủng hộ thêm các mẫu khác của shop.");

        Instant now = Instant.now();
        int idx = 0;
        for (var row : sampleProducts) {
            String pid = (String) row.get("product_id");
            String catPath = (String) row.get("normalized_path");
            String attrJson = (String) row.get("attributes");

            ProductSpecDocument specDoc = mongoReviews.buildSpecFromAttributes(pid, catPath, attrJson);
            mongo.save(specDoc);

            for (int r = 0; r < 2; r++) {
                ProductReviewDocument rev = new ProductReviewDocument();
                rev.setProductId(pid);
                rev.setAccountId(2L);
                rev.setAuthorName(authors.get((idx + r) % authors.size()));
                rev.setRating(r == 0 ? 5 : (idx % 2 == 0 ? 4 : 5));
                rev.setTitle(titles.get((idx + r) % titles.size()));
                rev.setComment(comments.get((idx + r) % comments.size()));
                rev.setPros(List.of("Bền đẹp", "Đúng mô tả"));
                rev.setCons(r == 0 ? List.of() : List.of("Hộp hơi móp nhẹ khi vận chuyển"));
                rev.setTags(List.of("gia-dung", "chat-luong"));
                rev.setVerifiedPurchase(r == 0);
                rev.setHelpfulCount(3 + ((idx + r) % 7));
                rev.setCreatedAt(now.minusSeconds(3600L * (idx + r + 1)));
                rev.setUpdatedAt(rev.getCreatedAt());
                mongo.insert(rev);
            }

            if (idx < 5) {
                ProductQuestionDocument q = new ProductQuestionDocument();
                q.setProductId(pid);
                q.setAccountId(2L);
                q.setAuthorName("Nguyễn Văn An");
                q.setQuestion("Sản phẩm này có sẵn hàng và bảo hành bao lâu vậy shop?");
                q.setCreatedAt(now.minusSeconds(7200L * (idx + 1)));
                q.setAnswers(List.of(new ProductQuestionDocument.AnswerEntry(
                        UUID.randomUUID().toString(),
                        1L,
                        "Quản trị viên Shop",
                        "ADMIN",
                        "Chào bạn, sản phẩm đang có sẵn trong kho và được hỗ trợ đổi trả trong 7 ngày nếu có lỗi nhà sản xuất.",
                        now.minusSeconds(3600L * (idx + 1)))));
                mongo.insert(q);
            }
            var summary = mongoReviews.summary(pid);
            search.updateRating(pid, summary.averageRating(), (int) summary.totalReviews());
            idx++;
        }
        log.info("Seeded sample MongoDB reviews, questions, and specs for {} products", sampleProducts.size());
    }

    private void seedRedisIfEmpty() {
        if (!redis.isLeaderboardEmpty()) {
            return;
        }
        var sampleProducts = jdbc.queryForList(
                "SELECT product_id FROM products WHERE immediate_disabled=FALSE ORDER BY id LIMIT 8",
                String.class);
        int rank = sampleProducts.size();
        for (String pid : sampleProducts) {
            for (int i = 0; i < rank * 3; i++) {
                redis.recordProductView(null, pid);
            }
            if (rank > 3) {
                redis.recordProductSold(pid, rank * 2L);
            }
            rank--;
        }
        for (String kw : List.of("coffee", "kettle", "kitchen", "storage", "mug", "lamp")) {
            redis.recordSearchKeyword(kw);
        }
        redis.setTempPromo("NOSQL2026", "Giảm 10% cho đơn hàng demo môn Dữ liệu NoSQL", Duration.ofHours(2));
        log.info("Seeded initial Redis leaderboards and TTL promo key");
    }
}
