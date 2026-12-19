package thesis.webplatform.nosql.mongo;

import java.time.Instant;
import java.util.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "product_specs")
public class ProductSpecDocument {
    @Id
    private String productId;
    private String categoryPath;
    private String brand;
    private List<String> highlights = new ArrayList<>();
    private Map<String, Object> specs = new LinkedHashMap<>();
    private List<String> tags = new ArrayList<>();
    private Instant updatedAt;

    public ProductSpecDocument() {}

    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public String getCategoryPath() { return categoryPath; }
    public void setCategoryPath(String categoryPath) { this.categoryPath = categoryPath; }
    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }
    public List<String> getHighlights() { return highlights; }
    public void setHighlights(List<String> highlights) { this.highlights = highlights == null ? new ArrayList<>() : new ArrayList<>(highlights); }
    public Map<String, Object> getSpecs() { return specs; }
    public void setSpecs(Map<String, Object> specs) { this.specs = specs == null ? new LinkedHashMap<>() : new LinkedHashMap<>(specs); }
    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags == null ? new ArrayList<>() : new ArrayList<>(tags); }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
