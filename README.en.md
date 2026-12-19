<h1 align="center">Shop NoSQL — Polyglot Persistence E-Commerce Platform</h1>

---

<p align="center">
  <a href="README.en.md"><img src="https://img.shields.io/badge/EN-ENGLISH-0969da?style=for-the-badge" alt="English"></a>
  <a href="README.md"><img src="https://img.shields.io/badge/VN-TI%E1%BA%BENG_VI%E1%BB%86T-6e7781?style=for-the-badge" alt="Tiếng Việt"></a>
</p>

<p align="center">
  A home &amp; kitchen e-commerce web application built on a <strong>Polyglot Persistence</strong> architecture, combining 4 specialized databases:
  <strong>MySQL 8 · MongoDB 7 · Redis 7 · Elasticsearch 8</strong> with <strong>Spring Boot 4.1.1</strong> &amp; <strong>Docker Compose</strong>.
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

## 1. Polyglot Persistence Architecture (4 Databases)

<p align="center">
  <img src="docs/images/fig1_architecture.png" alt="Polyglot Persistence Architecture — Shop NoSQL" width="88%"/>
</p>

| Database | Type | Docker Port | Responsibility |
|---|---|---|---|
| **MySQL 8.0.46** | Relational (RDBMS) | `3307` | Core **ACID** transactional data: Accounts & RBAC, Catalog (**15,714 products** / **1,332 categories**), Inventory (`CHECK reserved <= on_hand`), Carts, Orders & Payments (Flyway `V1..V19`). |
| **MongoDB 7** | Document Store | `27018` | 1–5 star product reviews with pros/cons & images (`product_reviews`), embedded Q&A with `answers[]` (`product_questions`), and polymorphic dynamic technical specs (`product_specs`). |
| **Redis 7** | Key-Value In-Memory | `6379` | **Cache-Aside** for product details (`TTL 600s`) & categories (`TTL 1800s`), real-time Top Viewed / Top Sold / Search Keyword leaderboards (`Sorted Set`), 10 recently viewed products (`List + 7-day TTL`), Flash Promo codes (`String + TTL`), Cache HIT/MISS metrics (`Hash`). |
| **Elasticsearch 8.15.3** | Search Engine | `9200` *(Kibana `5601`)* | Full-text & fuzzy search (`fuzziness: AUTO`, BM25) over **15,714 products**, instant `Autocomplete`, multi-dimensional filtering & Facet aggregations (`terms`), with automatic fallback to MySQL if ES is unavailable. |

---

## 2. Key Features

- **Core Commerce & Transactions (MySQL)**: RBAC authentication (Guest, Member, Admin), automatic guest-to-member cart merge on login, price-locked order creation with inventory reservation (`HELD`), and stock restoration on order cancellation.
- **Smart Search & Facets (Elasticsearch)**: Typo-tolerant search (e.g., `"coffe"`), multi-criteria filtering by brand/category/VND price range, facet counts, and real-time autocomplete starting from 2 characters.
- **Reviews, Q&A & Dynamic Specs (MongoDB)**: Full Review CRUD with MySQL-verified *Verified Purchase* badges, star distribution via **Aggregation Pipeline**, duplicate-safe helpful voting, embedded Q&A, and flexible per-category technical specs.
- **Caching & Real-Time Analytics (Redis)**: Cache-Aside with automatic eviction on admin catalog updates, real-time `/trending` leaderboards, recently viewed product history, and TTL-based flash promotions.
- **Modern UI & Admin Control**: **Dark / Light Mode** toggle, real-time 4-DB monitoring dashboard (`/admin/statistics`), one-click Elasticsearch reindexing, and full product lifecycle management (create, edit, discontinue, relist, direct image upload).

---

## 3. Benchmarks & Verification Results

| Metric | Measured Result |
|---|---|
| **Unit & Docker E2E Tests** | `127/127` Unit Tests passing (0 failures) · `11/11` Docker E2E scenarios |
| **Redis Cache-Aside** | **56 ms** on Cache HIT vs. **223 ms** on Cache MISS (~4× faster) |
| **Redis Throughput** | `redis-benchmark`: **144,927 req/s** (SET) and **133,333 req/s** (GET) |
| **MongoDB Compound Index** | **99.0% – 99.9%** reduction in scanned documents on a **10,000-review** benchmark |
| **Elasticsearch Fuzzy Search** | Fuzzy query `"coffe"` returns **1,642 products** in **~44 ms** (warm) |

---

## 4. Quick Start (Local Docker)

### Prerequisites
- **Docker Desktop** (running)
- **Java JDK 17+** (Maven Wrapper `mvnw` / `mvnw.cmd` included)

### Step 1: Start all 4 databases with Docker Compose
```powershell
docker compose up -d
```
*(Optional: launch Kibana Dev Tools on port `5601` via `docker compose --profile gui up -d`)*  
Verify all containers report `healthy`:
```powershell
docker compose ps
```

### Step 2: Run the Spring Boot application (`docker` profile)
On **Windows PowerShell**:
```powershell
.\mvnw.cmd spring-boot:run "-Dmaven.test.skip=true" "-Dspring-boot.run.profiles=docker"
```
On **Linux / macOS**:
```bash
./mvnw spring-boot:run -Dmaven.test.skip=true -Dspring-boot.run.profiles=docker
```

On first startup, the application automatically:
1. Applies Flyway migrations (`V1..V19`) to MySQL.
2. Seeds **15,714 products** from `data/amazon_home_kitchen_catalog_ready.csv`.
3. Indexes all products into **Elasticsearch** (`products`) and seeds sample data in **MongoDB** & **Redis**.

Open the application at: **http://127.0.0.1:8080**

> **Security Note**: Default credentials in `docker-compose.yml` and `application-docker.properties` are strictly for local development. For production deployments, supply all database credentials and secrets via external environment variables (`THESIS_DB_URL`, `THESIS_DB_APP_USER`, `THESIS_DB_APP_PASSWORD`, `SHOP_MONGO_URI`, `SHOP_REDIS_HOST`, `SHOP_ES_URI`).

---

## 5. Screenshots

| Home & Catalog | Elasticsearch Fuzzy Search |
|---|---|
| ![Home](docs/screenshots/01_home.png) | ![Elasticsearch Search](docs/screenshots/02_search_elasticsearch.png) |

| MongoDB Reviews & Q&A | Real-Time 4-DB Admin Dashboard |
|---|---|
| ![MongoDB Reviews](docs/screenshots/03_mongodb_reviews.png) | ![4-DB Admin Dashboard](docs/screenshots/05_admin_dashboard_4db.png) |

---

## 6. Project Structure

```text
shop-nosql/
├── src/                        # Spring Boot source code (Java 17, Thymeleaf, 127 Unit Tests)
├── data/                       # Source dataset of 15,714 Home & Kitchen products (CSV)
├── db-scripts/                 # Sample query & test scripts for MySQL, MongoDB, Redis, ES
├── db-backups/                 # Export/backup artifacts (JSON, BSON, RDB, NDJSON)
├── docs/
│   ├── images/                 # Architecture, Use Case, MySQL ERD & NoSQL data model diagrams
│   └── screenshots/            # Live application screenshots
├── docker-compose.yml          # Docker stack for 4 databases + Kibana
├── pom.xml                     # Maven configuration (Spring Boot 4.1.1)
├── README.md                   # Documentation (Vietnamese)
└── README.en.md                # Documentation (English)
```

---

## 7. Database Query Scripts & GUI Tools

Ready-to-run query scripts are available in `db-scripts/`:
- `db-scripts/mysql_queries.sql` — MySQL Workbench / DBeaver (`127.0.0.1:3307`)
- `db-scripts/mongodb_queries.js` — MongoDB Compass / `mongosh` (`mongodb://127.0.0.1:27018/shop_nosql`)
- `db-scripts/redis_commands.redis` & `db-scripts/test_redis.ps1` — Redis Insight / `redis-cli` (`127.0.0.1:6379`)
- `db-scripts/elasticsearch_queries.http` — Kibana Dev Tools (`http://127.0.0.1:5601`) / REST Client
