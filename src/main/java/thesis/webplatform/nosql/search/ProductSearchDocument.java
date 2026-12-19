package thesis.webplatform.nosql.search;

import java.time.Instant;
import java.util.List;

public record ProductSearchDocument(
        String productId,
        String title,
        String description,
        String categoryId,
        String categoryPath,
        String mainCategory,
        String brand,
        String color,
        String material,
        Long priceVnd,
        String availability,
        String imageUrl,
        List<String> attributesText,
        double avgRating,
        int reviewCount,
        Instant updatedAt
) {}
