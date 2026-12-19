package thesis.webplatform.nosql.mongo;

import java.time.Instant;
import java.util.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "product_reviews")
@CompoundIndex(name = "idx_review_product_created", def = "{'productId': 1, 'createdAt': -1}")
public class ProductReviewDocument {
    @Id
    private String id;

    @Indexed
    private String productId;
    private Long accountId;
    private String authorName;
    private int rating;
    private String title;
    private String comment;
    private List<String> pros = new ArrayList<>();
    private List<String> cons = new ArrayList<>();
    private List<String> tags = new ArrayList<>();
    private List<String> imageUrls = new ArrayList<>();
    private boolean verifiedPurchase;
    private int helpfulCount;
    private Set<Long> helpfulVoterIds = new LinkedHashSet<>();
    private Instant createdAt;
    private Instant updatedAt;

    public ProductReviewDocument() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }
    public int getRating() { return rating; }
    public void setRating(int rating) { this.rating = rating; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public List<String> getPros() { return pros; }
    public void setPros(List<String> pros) { this.pros = pros == null ? new ArrayList<>() : new ArrayList<>(pros); }
    public List<String> getCons() { return cons; }
    public void setCons(List<String> cons) { this.cons = cons == null ? new ArrayList<>() : new ArrayList<>(cons); }
    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags == null ? new ArrayList<>() : new ArrayList<>(tags); }
    public List<String> getImageUrls() { return imageUrls; }
    public void setImageUrls(List<String> imageUrls) { this.imageUrls = imageUrls == null ? new ArrayList<>() : new ArrayList<>(imageUrls); }
    public boolean isVerifiedPurchase() { return verifiedPurchase; }
    public void setVerifiedPurchase(boolean verifiedPurchase) { this.verifiedPurchase = verifiedPurchase; }
    public int getHelpfulCount() { return helpfulCount; }
    public void setHelpfulCount(int helpfulCount) { this.helpfulCount = helpfulCount; }
    public Set<Long> getHelpfulVoterIds() { return helpfulVoterIds; }
    public void setHelpfulVoterIds(Set<Long> helpfulVoterIds) { this.helpfulVoterIds = helpfulVoterIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(helpfulVoterIds); }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
