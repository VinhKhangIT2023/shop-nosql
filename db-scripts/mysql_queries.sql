-- MySQL 8.0.46 Script (Database: thesis_web, Docker port: 3307)
-- Schema duoc khoi tao tu dong qua Flyway (src/main/resources/db/migration/V1..V19)
USE thesis_web;

-- 1. Kiem tra tong quan du lieu nghiep vu chinh
SELECT
  (SELECT COUNT(*) FROM accounts) AS total_accounts,
  (SELECT COUNT(*) FROM categories WHERE state = 'ACTIVE') AS active_categories,
  (SELECT COUNT(*) FROM products WHERE immediate_disabled = FALSE) AS active_products,
  (SELECT COUNT(*) FROM orders) AS total_orders;

-- 2. Xem trang thai phat hanh catalog va ty gia hien hanh
SELECT pc.state AS publication_state, g.public_id AS active_generation, g.product_count,
       fx.provider, fx.rate AS usd_to_vnd_rate, fx.state AS fx_state
FROM publication_control pc
LEFT JOIN catalog_generations g ON g.id = pc.active_generation_id
LEFT JOIN fx_snapshots fx ON fx.id = g.fx_snapshot_id
WHERE pc.id = 1;

-- 3. Truy van top 10 san pham gia dung dang ban kem danh muc, gia VND va ton kho
SELECT p.product_id, r.title, c.normalized_path AS category_path,
       gp.effective_price_vnd, (i.on_hand - i.reserved) AS stock_available
FROM generation_products gp
JOIN publication_control pc ON pc.active_generation_id = gp.generation_id
JOIN products p ON p.id = gp.product_id
JOIN product_revisions r ON r.id = gp.revision_id
JOIN categories c ON c.id = r.category_id
JOIN inventory i ON i.product_id = p.id
WHERE p.immediate_disabled = FALSE AND gp.sellable = TRUE
ORDER BY p.id
LIMIT 10;

-- 4. Thong ke so luong san pham theo danh muc goc
SELECT SUBSTRING_INDEX(c.normalized_path, ' > ', 1) AS main_category,
       COUNT(*) AS product_count,
       ROUND(AVG(gp.effective_price_vnd), 0) AS avg_price_vnd
FROM generation_products gp
JOIN publication_control pc ON pc.active_generation_id = gp.generation_id
JOIN product_revisions r ON r.id = gp.revision_id
JOIN categories c ON c.id = r.category_id
GROUP BY main_category
ORDER BY product_count DESC;

-- 5. Xem danh sach don hang va chi tiet san pham da dat
SELECT o.public_id AS order_id, a.email_login, o.total_vnd,
       o.payment_state, o.fulfillment_state, o.created_at
FROM orders o
JOIN accounts a ON a.id = o.account_id
ORDER BY o.id DESC
LIMIT 20;

-- 6. Backup & Restore MySQL (chay tu PowerShell / Terminal)
-- Backup toan bo schema + du lieu:
--   docker exec shop-nosql-mysql mysqldump -uroot -proot_password thesis_web > thesis_web_backup.sql
-- Restore lai database:
--   Get-Content thesis_web_backup.sql | docker exec -i shop-nosql-mysql mysql -uroot -proot_password thesis_web
