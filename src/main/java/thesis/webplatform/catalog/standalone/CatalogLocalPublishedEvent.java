package thesis.webplatform.catalog.standalone;

public record CatalogLocalPublishedEvent(String productId, String categoryId, boolean fullCatalog) {
    public static CatalogLocalPublishedEvent product(String productId) {
        return new CatalogLocalPublishedEvent(productId, null, false);
    }

    public static CatalogLocalPublishedEvent full() {
        return new CatalogLocalPublishedEvent(null, null, true);
    }
}
