package thesis.webplatform.config;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Builds compact numbered pagination tokens (0-indexed page numbers, with -1 representing an ellipsis).
 */
public final class PaginationTokens {
    private PaginationTokens() {}

    public static int totalPages(long totalItems, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        if (totalItems <= 0) {
            return 1;
        }
        long pages = (totalItems + safeSize - 1L) / safeSize;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, pages));
    }

    public static List<Integer> build(int currentPage, long totalItems, int pageSize) {
        int totalPages = totalPages(totalItems, pageSize);
        if (totalPages <= 1) {
            return List.of(0);
        }
        int current = Math.max(0, Math.min(currentPage, totalPages - 1));
        if (totalPages <= 7) {
            List<Integer> all = new ArrayList<>(totalPages);
            for (int i = 0; i < totalPages; i++) {
                all.add(i);
            }
            return all;
        }

        TreeSet<Integer> pages = new TreeSet<>();
        pages.add(0);
        pages.add(totalPages - 1);

        if (current <= 3) {
            for (int i = 0; i <= Math.min(3, totalPages - 1); i++) {
                pages.add(i);
            }
            if (current == 3 && totalPages > 4) {
                pages.add(4);
            }
        } else if (current >= totalPages - 4) {
            for (int i = Math.max(0, totalPages - 4); i < totalPages; i++) {
                pages.add(i);
            }
            if (current == totalPages - 4 && totalPages > 4) {
                pages.add(current - 1);
            }
        } else {
            pages.add(current - 1);
            pages.add(current);
            pages.add(current + 1);
        }

        List<Integer> tokens = new ArrayList<>();
        Integer prev = null;
        for (int p : pages) {
            if (prev != null && p - prev > 1) {
                tokens.add(-1);
            }
            tokens.add(p);
            prev = p;
        }
        return tokens;
    }
}
