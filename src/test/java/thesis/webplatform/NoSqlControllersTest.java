package thesis.webplatform;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import thesis.webplatform.account.AccountRepository;
import thesis.webplatform.cart.CartLoginSuccessHandler;
import thesis.webplatform.catalog.CatalogReadService;
import thesis.webplatform.config.PasswordConfig;
import thesis.webplatform.config.SecurityConfig;
import thesis.webplatform.nosql.mongo.MongoReviewService;
import thesis.webplatform.nosql.mongo.ReviewController;
import thesis.webplatform.nosql.redis.RedisNoSqlService;
import thesis.webplatform.nosql.redis.TrendingController;
import thesis.webplatform.nosql.search.ProductSearchService;
import thesis.webplatform.nosql.search.SearchController;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({TrendingController.class, SearchController.class, ReviewController.class})
@Import({SecurityConfig.class, PasswordConfig.class})
@ActiveProfiles("web-foundation-test")
class NoSqlControllersTest {
    @Autowired MockMvc mvc;
    @MockitoBean UserDetailsService users;
    @MockitoBean AccountRepository accounts;
    @MockitoBean CartLoginSuccessHandler cartLogin;
    @MockitoBean CatalogReadService catalog;
    @MockitoBean RedisNoSqlService redis;
    @MockitoBean ProductSearchService search;
    @MockitoBean MongoReviewService mongoReviews;

    @Test
    void trendingPageAndApiRenderCleanly() throws Exception {
        var card = new CatalogReadService.Card(
                "SKU_1", "Bình giữ nhiệt Inox", "cat-1", "Home > Kitchen", "Mô tả",
                Map.of("brand", "DemoBrand"), null, List.of(), "250000", "FIXED_VND", null, "gen", "AVAILABLE", null);
        when(redis.topViewedIds(10)).thenReturn(List.of(Map.entry("SKU_1", 15L)));
        when(redis.topSoldIds(10)).thenReturn(List.of());
        when(redis.topSearchKeywords(12)).thenReturn(List.of(new RedisNoSqlService.KeywordScore("kitchen", 4L)));
        when(redis.recentViewedIds(any(), anyInt())).thenReturn(List.of());
        when(redis.getTempPromo("NOSQL2026")).thenReturn("Giảm 10% demo");
        when(redis.getTempPromoTtlSeconds("NOSQL2026")).thenReturn(1200L);
        when(catalog.detail("SKU_1")).thenReturn(card);

        mvc.perform(get("/trending"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bảng xếp hạng sản phẩm nổi bật")))
                .andExpect(content().string(containsString("Bình giữ nhiệt Inox")))
                .andExpect(content().string(containsString("NOSQL2026")));

        mvc.perform(get("/api/trending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.top_viewed[0].id").value("SKU_1"))
                .andExpect(jsonPath("$.data.top_keywords[0].keyword").value("kitchen"));
    }

    @Test
    void searchSuggestAndFallbackWork() throws Exception {
        when(search.suggest("kit")).thenReturn(List.of(Map.of("productId", "SKU_1", "title", "Kitchen Kettle", "brand", "Demo", "priceVnd", "200000")));
        when(search.search(any(), any(), any(), any(), any(), any(), anyInt(), anyInt())).thenReturn(Optional.empty());
        when(catalog.list(any())).thenReturn(new CatalogReadService.Page("AVAILABLE", "gen", 0, 20, 0, List.of(), List.of()));

        mvc.perform(get("/api/search/suggest").param("q", "kit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productId").value("SKU_1"));

        mvc.perform(get("/api/search/products").param("keyword", "kit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.engine").value("mysql-fallback"));
    }

    @Test
    void reviewsRequireAuthForWriteAndAllowPublicRead() throws Exception {
        when(mongoReviews.listReviews(eq("SKU_1"), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new MongoReviewService.ReviewPage(new MongoReviewService.ReviewSummary(4.5, 2, Map.of(5, 1L, 4, 1L)), List.of(), 0, 0, 10));

        mvc.perform(get("/api/reviews/SKU_1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.averageRating").value(4.5));

        mvc.perform(post("/api/reviews/SKU_1").with(csrf())
                        .contentType("application/json")
                        .content("{\"rating\":5,\"title\":\"Good\",\"comment\":\"Very nice\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/questions/SKU_1").with(user("member").roles("MEMBER")))
                .andExpect(status().isOk());
    }
}
