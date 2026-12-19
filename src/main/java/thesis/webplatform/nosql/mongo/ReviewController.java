package thesis.webplatform.nosql.mongo;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import thesis.webplatform.account.AccountPrincipal;
import thesis.webplatform.catalog.CatalogRequestException;
import thesis.webplatform.config.ApiResponses;
import thesis.webplatform.media.MediaException;
import thesis.webplatform.media.SafeImageDecoder;

@RestController
public class ReviewController {
    private final MongoReviewService reviews;
    private final SafeImageDecoder imageDecoder;
    private final Path reviewImagesDir;

    public ReviewController(MongoReviewService reviews,
                            SafeImageDecoder imageDecoder,
                            @Value("${thesis.media.root:../shop-nosql-media}") String mediaRoot) {
        this.reviews = reviews;
        this.imageDecoder = imageDecoder;
        Path base = Path.of(mediaRoot == null || mediaRoot.isBlank() ? "../shop-nosql-media" : mediaRoot)
                .toAbsolutePath().normalize();
        this.reviewImagesDir = base.resolve("review-images");
        try {
            Files.createDirectories(this.reviewImagesDir);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot initialize review images directory", ex);
        }
    }

    @GetMapping("/api/reviews/{productId}")
    public ResponseEntity<Map<String, Object>> listReviews(
            @PathVariable String productId,
            @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) Boolean verified,
            @RequestParam(defaultValue = "newest") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(ApiResponses.success(reviews.listReviews(productId, rating, verified, sort, page, size)));
    }

    @PostMapping(path = "/api/reviews/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadReviewImage(
            @AuthenticationPrincipal AccountPrincipal actor,
            @RequestPart("file") MultipartFile file) {
        if (actor == null) {
            throw new CatalogRequestException(401, "AUTHENTICATION_REQUIRED", "Vui lòng đăng nhập để tải ảnh đánh giá.");
        }
        if (file == null || file.isEmpty()) {
            throw new CatalogRequestException(422, "INVALID_IMAGE", "Vui lòng chọn tệp ảnh JPEG hoặc PNG.");
        }
        String ct = file.getContentType();
        if ("image/jpg".equalsIgnoreCase(ct)) {
            ct = "image/jpeg";
        }
        try {
            SafeImageDecoder.CleanImage clean = imageDecoder.clean(file.getInputStream(), ct);
            String filename = UUID.randomUUID() + "." + clean.extension();
            Path target = reviewImagesDir.resolve(filename);
            Files.write(target, clean.bytes(), StandardOpenOption.CREATE_NEW);
            return ResponseEntity.status(201).body(ApiResponses.success(Map.of(
                    "url", "/api/reviews/images/" + filename,
                    "contentType", clean.contentType(),
                    "size", clean.bytes().length)));
        } catch (MediaException ex) {
            throw new CatalogRequestException(ex.status(), ex.code(), "Ảnh phải là JPEG hoặc PNG dung lượng tối đa 5 MiB.");
        } catch (IOException ex) {
            throw new CatalogRequestException(503, "UPLOAD_FAILED", "Không thể lưu ảnh đánh giá lúc này.");
        }
    }

    @GetMapping("/api/reviews/images/{filename}")
    public ResponseEntity<byte[]> getReviewImage(@PathVariable String filename) {
        if (filename == null || !filename.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)")) {
            return ResponseEntity.notFound().build();
        }
        try {
            Path target = reviewImagesDir.resolve(filename).normalize();
            if (!target.startsWith(reviewImagesDir) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                return ResponseEntity.notFound().build();
            }
            byte[] bytes = Files.readAllBytes(target);
            MediaType mediaType = filename.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(7)))
                    .header("X-Content-Type-Options", "nosniff")
                    .body(bytes);
        } catch (IOException ex) {
            return ResponseEntity.status(503).build();
        }
    }

    @PostMapping("/api/reviews/{productId}")
    public ResponseEntity<Map<String, Object>> createReview(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable String productId,
            @RequestBody MongoReviewService.CreateReviewInput input) {
        return ResponseEntity.status(201).body(ApiResponses.success(reviews.createReview(actor, productId, input)));
    }

    @PatchMapping("/api/reviews/{reviewId}")
    public ResponseEntity<Map<String, Object>> updateReview(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable String reviewId,
            @RequestBody MongoReviewService.CreateReviewInput input) {
        return ResponseEntity.ok(ApiResponses.success(reviews.updateReview(actor, reviewId, input)));
    }

    @DeleteMapping("/api/reviews/{reviewId}")
    public ResponseEntity<Map<String, Object>> deleteReview(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable String reviewId) {
        reviews.deleteReview(actor, reviewId);
        return ResponseEntity.ok(ApiResponses.success(Map.of("deleted", true, "reviewId", reviewId)));
    }

    @PostMapping("/api/reviews/{reviewId}/helpful")
    public ResponseEntity<Map<String, Object>> toggleHelpful(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable String reviewId) {
        return ResponseEntity.ok(ApiResponses.success(reviews.toggleHelpful(actor, reviewId)));
    }

    @GetMapping("/api/questions/{productId}")
    public ResponseEntity<Map<String, Object>> listQuestions(@PathVariable String productId) {
        return ResponseEntity.ok(ApiResponses.success(reviews.listQuestions(productId)));
    }

    @PostMapping("/api/questions/{productId}")
    public ResponseEntity<Map<String, Object>> askQuestion(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable String productId,
            @RequestBody Map<String, String> body) {
        return ResponseEntity.status(201).body(ApiResponses.success(reviews.askQuestion(actor, productId, body.get("question"))));
    }

    @PostMapping("/api/questions/{questionId}/answers")
    public ResponseEntity<Map<String, Object>> answerQuestion(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable String questionId,
            @RequestBody Map<String, String> body) {
        return ResponseEntity.status(201).body(ApiResponses.success(reviews.answerQuestion(actor, questionId, body.get("content"))));
    }

    @ExceptionHandler(CatalogRequestException.class)
    public ResponseEntity<Map<String, Object>> handleError(CatalogRequestException ex) {
        return ResponseEntity.status(ex.status()).body(ApiResponses.error(ex.code(), ex.getMessage()));
    }
}
