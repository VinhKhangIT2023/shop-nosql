package thesis.webplatform.catalog.standalone;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.Types;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import thesis.webplatform.account.*;
import thesis.webplatform.catalog.*;
import thesis.webplatform.pricing.VndPricing;

/**
 * Standalone catalog bootstrap and local publication without external AI sync.
 * Ensures dataset import, default FX snapshot, demo accounts, and immediate publication.
 */
@Service
@Order(10)
public class CatalogStandaloneService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(CatalogStandaloneService.class);

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final CatalogSourceReader reader;
    private final CatalogImportService imports;
    private final Clock clock;

    @Value("${thesis.catalog.bootstrap-on-startup:false}")
    private boolean bootstrapOnStartup;

    @Value("${thesis.catalog.auto-publish-local:false}")
    private boolean autoPublishLocal;

    @Value("${thesis.catalog.source-path:data/amazon_home_kitchen_catalog_ready.csv}")
    private String sourcePath;

    @Value("${thesis.catalog.initial-stock:10}")
    private long initialStock;

    @Value("${thesis.catalog.default-usd-vnd-rate:25450}")
    private BigDecimal defaultUsdVndRate;

    public CatalogStandaloneService(JdbcTemplate jdbc, AccountRepository accounts, PasswordEncoder passwords,
                                    CatalogSourceReader reader, CatalogImportService imports, Clock clock) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.passwords = passwords;
        this.reader = reader;
        this.imports = imports;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!bootstrapOnStartup) {
            return;
        }
        try {
            ensureDemoAccounts();
            ensureDefaultFxSnapshot();
            ensureDatasetImported();
            ensureCatalogPublished();
        } catch (Exception ex) {
            log.error("Standalone bootstrap failed: {}", ex.getMessage(), ex);
        }
    }

    @Transactional
    public void ensureDemoAccounts() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM accounts", Long.class);
        if (count != null && count > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        var admin = Account.register("admin@shopnosql.local", "admin@shopnosql.local",
                "Quản trị viên Shop", passwords.encode("Admin@123456"), now);
        // Set role ADMIN and mark verified immediately for standalone demo
        var savedAdmin = accounts.saveAndFlush(admin);
        jdbc.update("UPDATE accounts SET role='ADMIN', email_verified_at=?, must_change_password=FALSE WHERE id=?",
                now, savedAdmin.getId());
        jdbc.update("UPDATE admin_guard SET bootstrap_account_id=?, bootstrap_completed_at=?, revision=revision+1 WHERE id=1",
                savedAdmin.getId(), now);

        var member = Account.register("user@shopnosql.local", "user@shopnosql.local",
                "Nguyễn Văn An", passwords.encode("User@123456"), now);
        member.verifyEmail(now);
        accounts.saveAndFlush(member);
        log.info("Seeded demo accounts: admin@shopnosql.local / Admin@123456 and user@shopnosql.local / User@123456");
    }

    @Transactional
    public Long ensureDefaultFxSnapshot() {
        var existing = jdbc.queryForList(
                "SELECT id FROM fx_snapshots WHERE state='VALIDATED' ORDER BY id DESC LIMIT 1", Long.class);
        if (!existing.isEmpty()) {
            Long fxId = existing.get(0);
            jdbc.update("UPDATE fx_fetch_control SET last_snapshot_id=?, revision=revision+1 WHERE id=1 AND last_snapshot_id IS NULL", fxId);
            return fxId;
        }
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        String publicId = UUID.randomUUID().toString();
        String hash = sha256("LOCAL_DEFAULT:" + defaultUsdVndRate.toPlainString());
        jdbc.update("INSERT INTO fx_snapshots(public_id,provider,base,quote,rate,source_updated_at,next_update_at,fetched_at,response_hash,state) "
                        + "VALUES(?,'LOCAL_DEFAULT','USD','VND',?,?,?,?,?,'VALIDATED')",
                publicId, defaultUsdVndRate, now, now.plusDays(365), now, hash);
        Long fxId = jdbc.queryForObject("SELECT id FROM fx_snapshots WHERE public_id=?", Long.class, publicId);
        jdbc.update("UPDATE fx_fetch_control SET last_snapshot_id=?, last_attempt_at=?, revision=revision+1 WHERE id=1", fxId, now);
        log.info("Seeded default FX snapshot: 1 USD = {} VND", defaultUsdVndRate);
        return fxId;
    }

    public void ensureDatasetImported() {
        Long productCount = jdbc.queryForObject("SELECT COUNT(*) FROM products", Long.class);
        if (productCount != null && productCount > 0) {
            return;
        }
        Path csvPath = Path.of(sourcePath);
        if (!Files.isRegularFile(csvPath)) {
            log.warn("Catalog CSV not found at {}. Skipping initial dataset import.", csvPath.toAbsolutePath());
            return;
        }
        try {
            byte[] bytes = Files.readAllBytes(csvPath);
            String sha256 = sha256(bytes);
            log.info("Importing catalog CSV {} ({} bytes)...", csvPath.getFileName(), bytes.length);
            var snapshot = reader.read(csvPath, sha256);
            var receipt = imports.importSnapshot(snapshot, initialStock);
            log.info("Catalog imported: {} ({} products)", receipt.outcome(), receipt.recordCount());
        } catch (Exception ex) {
            log.error("Failed to import CSV {}: {}", csvPath, ex.getMessage(), ex);
        }
    }

    @Transactional
    public void ensureCatalogPublished() {
        String state = jdbc.queryForObject("SELECT state FROM publication_control WHERE id=1", String.class);
        Long activeGen = jdbc.queryForObject("SELECT active_generation_id FROM publication_control WHERE id=1", Long.class);
        if ("AVAILABLE".equals(state) && activeGen != null) {
            return;
        }
        publishLatestGeneration();
    }

    @Transactional
    public void publishLatestGeneration() {
        Long fxId = ensureDefaultFxSnapshot();
        BigDecimal fxRate = jdbc.queryForObject("SELECT rate FROM fx_snapshots WHERE id=?", BigDecimal.class, fxId);

        var gens = jdbc.queryForList(
                "SELECT id, public_id, state FROM catalog_generations ORDER BY id DESC LIMIT 1");
        if (gens.isEmpty()) {
            return;
        }
        long genId = ((Number) gens.get(0).get("id")).longValue();
        String genPublicId = (String) gens.get(0).get("public_id");
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        // Activate all pending categories
        jdbc.update("UPDATE categories SET state='ACTIVE', updated_at=? WHERE state='PENDING'", now);
        jdbc.update("INSERT IGNORE INTO generation_categories(generation_id, category_id) SELECT ?, id FROM categories", genId);

        // Set-based update computes VND price and sellable flag in a single round-trip
        int updated = jdbc.update(
                "UPDATE generation_products gp "
                        + "JOIN products p ON p.id=gp.product_id "
                        + "JOIN product_revisions r ON r.id=gp.revision_id "
                        + "SET gp.effective_price_vnd = CASE WHEN r.pricing_mode='FIXED_VND' THEN r.fixed_price_vnd "
                        + "ELSE ROUND(r.source_price_usd * ?, 0) END, "
                        + "gp.fx_snapshot_id = CASE WHEN r.pricing_mode='FIXED_VND' THEN NULL ELSE ? END, "
                        + "gp.sellable = (p.immediate_disabled = FALSE) "
                        + "WHERE gp.generation_id=?",
                fxRate, fxId, genId);

        String manifestHash = sha256("LOCAL_ACTIVE:" + genPublicId + ":" + updated);
        String proofJson = "{\"mode\":\"LOCAL_STANDALONE\",\"products\":" + updated + "}";

        jdbc.update("UPDATE catalog_generations SET state='RETIRED' WHERE state='ACTIVE' AND id<>?", genId);
        jdbc.update("UPDATE catalog_generations SET fx_snapshot_id=?, state='ACTIVE', manifest_hash=?, proof_json=?, prepared_at=COALESCE(prepared_at,?), activated_at=? WHERE id=?",
                fxId, manifestHash, proofJson, now, now, genId);
        jdbc.update("UPDATE catalog_sync_jobs SET state='DONE', error_code=NULL, updated_at=? WHERE generation_id=?", now, genId);
        jdbc.update("UPDATE publication_control SET active_generation_id=?, switching_job_id=NULL, state='AVAILABLE', revision=revision+1 WHERE id=1", genId);
        log.info("Published catalog generation {} ({} products) as AVAILABLE", genPublicId, updated);
    }

    public boolean isAutoPublishLocal() {
        return autoPublishLocal;
    }

    private static String sha256(String input) {
        return sha256(input.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
