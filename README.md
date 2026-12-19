<h1 align="center">Shop NoSQL — Website Bán Đồ Gia Dụng Đa Cơ Sở Dữ Liệu</h1>

---

<p align="center">
  <a href="README.en.md"><img src="https://img.shields.io/badge/EN-ENGLISH-6e7781?style=for-the-badge" alt="English"></a>
  <a href="README.md"><img src="https://img.shields.io/badge/VN-TI%E1%BA%BENG_VI%E1%BB%86T-0969da?style=for-the-badge" alt="Tiếng Việt"></a>
</p>

<p align="center">
  Nền tảng thương mại điện tử kiến trúc <strong>Polyglot Persistence</strong> tích hợp đồng thời 4 hệ quản trị cơ sở dữ liệu:
  <strong>MySQL 8 · MongoDB 7 · Redis 7 · Elasticsearch 8</strong> trên nền <strong>Spring Boot 4.1.1</strong> &amp; <strong>Docker Compose</strong>.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-17-orange?style=flat-square&logo=openjdk" alt="Java 17"/>
  <img src="https://img.shields.io/badge/Spring_Boot-4.1.1-6DB33F?style=flat-square&logo=springboot" alt="Spring Boot"/>
  <img src="https://img.shields.io/badge/MySQL-8.0.46-4479A1?style=flat-square&logo=mysql&logoColor=white" alt="MySQL"/>
  <img src="https://img.shields.io/badge/MongoDB-7-47A248?style=flat-square&logo=mongodb&logoColor=white" alt="MongoDB"/>
  <img src="https://img.shields.io/badge/Redis-7-DC382D?style=flat-square&logo=redis&logoColor=white" alt="Redis"/>
  <img src="https://img.shields.io/badge/Elasticsearch-8.15.3-005571?style=flat-square&logo=elasticsearch&logoColor=white" alt="Elasticsearch"/>
  <img src="https://img.shields.io/badge/Docker_Compose-Ready-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker"/>
</p>

---

## 1. Kiến trúc Polyglot Persistence (4 Cơ sở dữ liệu)

<p align="center">
  <img src="docs/images/fig1_architecture.png" alt="Kiến trúc Polyglot Persistence — Shop NoSQL" width="88%"/>
</p>

| Hệ CSDL | Phân loại | Cổng Docker | Vai trò trong hệ thống |
|---|---|---|---|
| **MySQL 8.0.46** | Quan hệ (RDBMS) | `3307` | Dữ liệu nghiệp vụ lõi đảm bảo **ACID**: Tài khoản & phân quyền RBAC, Catalog **15.714 sản phẩm** / **1.332 danh mục**, Tồn kho (`CHECK reserved <= on_hand`), Giỏ hàng, Đơn hàng & Thanh toán (Flyway `V1..V19`). |
| **MongoDB 7** | Document Store | `27018` | Đánh giá 1–5 sao kèm ảnh & ưu/nhược điểm (`product_reviews`), Hỏi đáp nhúng mảng `answers[]` (`product_questions`), Thông số kỹ thuật động theo ngành hàng (`product_specs`). |
| **Redis 7** | Key-Value In-Memory | `6379` | **Cache-Aside** chi tiết sản phẩm (`TTL 600s`) & danh mục (`TTL 1800s`), Bảng xếp hạng Top Xem / Top Bán / Từ khóa (`Sorted Set`), Lịch sử 10 sản phẩm vừa xem (`List + TTL 7 ngày`), Mã ưu đãi ngắn hạn (`String + TTL`), Thống kê HIT/MISS (`Hash`). |
| **Elasticsearch 8.15.3** | Search Engine | `9200` *(Kibana `5601`)* | Tìm kiếm toàn văn & gần đúng (`fuzziness: AUTO`, BM25) trên **15.714 sản phẩm**, gợi ý từ khóa tức thì (`Autocomplete`), lọc đa chiều & thống kê Facet (`terms aggregations`), tự động dự phòng về MySQL khi ES gián đoạn. |

---

## 2. Tính năng nổi bật

- **Mua sắm & Giao dịch lõi (MySQL)**: Đăng ký/đăng nhập RBAC (Guest, Member, Admin), giỏ hàng tạm tự gộp khi đăng nhập, đặt hàng khóa giá và giữ tồn kho chống bán âm, hủy đơn hoàn kho.
- **Tìm kiếm thông minh (Elasticsearch)**: Tìm sai chính tả (ví dụ `"coffe"`), lọc đa chiều theo thương hiệu/danh mục/khoảng giá VND, gợi ý tức thì khi nhập từ 2 ký tự.
- **Tương tác & Thông số động (MongoDB)**: CRUD đánh giá 1–5 sao có gắn nhãn *Đã mua hàng* (đối chiếu MySQL), lọc & tổng hợp phân bố sao bằng **Aggregation Pipeline**, bình chọn hữu ích chống trùng, Q&A nhúng và thông số kỹ thuật động.
- **Tăng tốc & Thời gian thực (Redis)**: Cache-Aside tự động xóa đệm khi Admin cập nhật sản phẩm, trang xu hướng `/trending` cập nhật thời gian thực, thanh sản phẩm vừa xem và Flash Promo có TTL.
- **Quản trị & Giao diện hiện đại**: Hỗ trợ **Dark / Light Mode**, Dashboard `/admin/statistics` đồng bộ số liệu 4 CSDL thời gian thực, Reindex Elasticsearch một chạm, quản trị sản phẩm (thêm/sửa/ngừng bán/mở bán lại, tải ảnh trực tiếp).

---

## 3. Kết quả kiểm thử & Hiệu năng thực đo

| Hạng mục | Kết quả đạt được |
|---|---|
| **Unit Test & E2E Docker** | `127/127` Unit Tests (0 lỗi) · `11/11` kịch bản E2E Docker |
| **Redis Cache-Aside** | Cache HIT đạt **56 ms** so với MISS **223 ms** (nhanh hơn ~4 lần) |
| **Redis Throughput** | `redis-benchmark` đạt **144.927 req/s** (SET) và **133.333 req/s** (GET) |
| **MongoDB Compound Index** | Giảm **99,0% – 99,9%** số tài liệu phải quét trên tập benchmark **10.000 đánh giá** |
| **Elasticsearch Fuzzy Search** | Tìm gần đúng `"coffe"` trả về **1.642 sản phẩm** trong **~44 ms** (warm) |

---

## 4. Hướng dẫn khởi chạy nhanh (Local Docker)

### Yêu cầu môi trường
- **Docker Desktop** (đang chạy)
- **Java JDK 17+** (đi kèm sẵn Maven Wrapper `mvnw` / `mvnw.cmd`)

### Bước 1: Khởi động 4 cơ sở dữ liệu bằng Docker Compose
```powershell
docker compose up -d
```
*(Tùy chọn mở thêm Kibana Dev Tools ở cổng `5601`: `docker compose --profile gui up -d`)*  
Kiểm tra các container đều ở trạng thái `healthy`:
```powershell
docker compose ps
```

### Bước 2: Chạy ứng dụng Spring Boot (profile `docker`)
Trên **Windows PowerShell**:
```powershell
.\mvnw.cmd spring-boot:run "-Dmaven.test.skip=true" "-Dspring-boot.run.profiles=docker"
```
Trên **Linux / macOS**:
```bash
./mvnw spring-boot:run -Dmaven.test.skip=true -Dspring-boot.run.profiles=docker
```

Khi khởi chạy lần đầu, hệ thống tự động:
1. Chạy Flyway migration (`V1..V19`) trên MySQL.
2. Nạp **15.714 sản phẩm** từ `data/amazon_home_kitchen_catalog_ready.csv`.
3. Index toàn bộ sản phẩm vào **Elasticsearch** (`products`) và khởi tạo dữ liệu mẫu trên **MongoDB** & **Redis**.

Truy cập ứng dụng tại: **http://127.0.0.1:8080**

> **Lưu ý bảo mật**: Các thông số kết nối trong `docker-compose.yml` và `application-docker.properties` chỉ dành cho môi trường phát triển cục bộ (local dev). Khi triển khai thực tế (production), hãy cấu hình mật khẩu và biến môi trường riêng bên ngoài mã nguồn (`THESIS_DB_URL`, `THESIS_DB_APP_USER`, `THESIS_DB_APP_PASSWORD`, `SHOP_MONGO_URI`, `SHOP_REDIS_HOST`, `SHOP_ES_URI`).

---

## 5. Hình ảnh giao diện thực tế

| Trang chủ & Danh mục | Tìm kiếm gần đúng Elasticsearch |
|---|---|
| ![Trang chủ](docs/screenshots/01_home.png) | ![Tìm kiếm Elasticsearch](docs/screenshots/02_search_elasticsearch.png) |

| Đánh giá & Q&A trên MongoDB | Dashboard quản trị 4 CSDL thời gian thực |
|---|---|
| ![Đánh giá MongoDB](docs/screenshots/03_mongodb_reviews.png) | ![Dashboard 4 CSDL](docs/screenshots/05_admin_dashboard_4db.png) |

---

## 6. Cấu trúc thư mục dự án

```text
shop-nosql/
├── src/                        # Mã nguồn Spring Boot (Java 17, Thymeleaf, 127 Unit Tests)
├── data/                       # Tập dữ liệu nguồn 15.714 sản phẩm (CSV)
├── db-scripts/                 # Script truy vấn mẫu cho MySQL, MongoDB, Redis, Elasticsearch
├── db-backups/                 # Minh chứng xuất/sao lưu dữ liệu (JSON, BSON, RDB, NDJSON)
├── docs/
│   ├── images/                 # Sơ đồ kiến trúc, Use Case, ERD MySQL, Mô hình 3 hệ NoSQL
│   └── screenshots/            # Ảnh chụp giao diện hệ thống thực tế
├── docker-compose.yml          # Hạ tầng Docker cho 4 CSDL + Kibana
├── pom.xml                     # Cấu hình Maven Spring Boot 4.1.1
├── README.md                   # Tài liệu giới thiệu (Tiếng Việt)
└── README.en.md                # Documentation (English)
```

---

## 7. Script truy vấn & Công cụ GUI

Thư mục `db-scripts/` cung cấp sẵn các kịch bản kiểm chứng cho từng hệ CSDL:
- `db-scripts/mysql_queries.sql` — MySQL Workbench / DBeaver (`127.0.0.1:3307`)
- `db-scripts/mongodb_queries.js` — MongoDB Compass / `mongosh` (`mongodb://127.0.0.1:27018/shop_nosql`)
- `db-scripts/redis_commands.redis` & `db-scripts/test_redis.ps1` — Redis Insight / `redis-cli` (`127.0.0.1:6379`)
- `db-scripts/elasticsearch_queries.http` — Kibana Dev Tools (`http://127.0.0.1:5601`) / REST Client
