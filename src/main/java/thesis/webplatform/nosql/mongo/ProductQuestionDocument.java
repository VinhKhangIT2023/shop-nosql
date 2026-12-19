package thesis.webplatform.nosql.mongo;

import java.time.Instant;
import java.util.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "product_questions")
public class ProductQuestionDocument {
    public record AnswerEntry(String id, Long accountId, String authorName, String role, String content, Instant createdAt) {}

    @Id
    private String id;

    @Indexed
    private String productId;
    private Long accountId;
    private String authorName;
    private String question;
    private List<AnswerEntry> answers = new ArrayList<>();
    private Instant createdAt;

    public ProductQuestionDocument() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public List<AnswerEntry> getAnswers() { return answers; }
    public void setAnswers(List<AnswerEntry> answers) { this.answers = answers == null ? new ArrayList<>() : new ArrayList<>(answers); }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
