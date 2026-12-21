# ExpenseTracker Backend - Copilot Instructions

This file helps Copilot sessions work effectively in the ExpenseTracker backend repository. It covers build/test commands, architecture, and codebase conventions. For deeper implementation details (entities, API reference, scheduler behavior, cache, exceptions), see `.github/copilot-instructions/project-overview.md`.

## 1. Build, test, and lint commands

**Build system:** Maven, Spring Boot 3.2.0, Java 20. Wrapper scripts: `mvnw` and `mvnw.cmd` (repo root).

- Full build (skips tests — there are no tests in the repo):
  ```
  mvn clean package -DskipTests
  ```
  or with the wrapper:
  ```
  ./mvnw clean package -DskipTests
  ```
- Run the app locally with the local profile (uses a direct MySQL datasource at `jdbc:mysql://192.168.0.106:3306/expense_tracker`):
  ```
  ./mvnw spring-boot:run -Dspring.profiles.active=local
  ```
- Compile only:
  ```
  ./mvnw compile
  ```
- There are **no unit/integration tests** in `src/test/`. If you add tests, place them under `src/test/java/com/expensetracker/` and run with `./mvnw test`.
- No linting plugin is configured in `pom.xml`. Code style follows the conventions in section 3.

**CI:** `.github/workflows/backend-ci.yml` runs on a self-hosted runner: `git pull origin main`, then `mvn clean package -DskipTests`, then `systemctl restart expense-tracker-backend`.

## 2. High-level architecture

**Stack:** Spring Boot 3.2.0 (Java 20), MySQL via Spring Data JPA/JDBC (`spring.jpa.hibernate.ddl-auto=none` — no migrations; schema changes coordinated externally), Spring Security with JWT access tokens in HttpOnly cookies, Spring `@Scheduled` jobs, in-memory `ConcurrentMapCacheManager` cache, Apache POI/OpenPDF for Excel/PDF export, Apache PDFBox for bank statement parsing, Spring Mail.

**Entry point:** `src/main/java/com/expensetracker/ExpenseTrackerApplication.java` — `@SpringBootApplication` + `@EnableScheduling`. Server port: `8081`.

**Layering (base package `com.expensetracker`):**
- `controller/` — `@RestController` classes, `/api/...` paths, constructor injection, slf4j logging, request validation delegated to services/validators.
- `service/` — `@Service` business logic; `@Transactional` for multi-row mutations and estimate/balance syncs; cache reads/writes with `@Cacheable`/`@CacheEvict`.
- `repository/` — Spring Data JPA `JpaRepository` interfaces; some implement `JpaSpecificationExecutor` (expense, income).
- `model/` — JPA entities with Lombok (`@Data`, `@NoArgsConstructor`, `@AllArgsConstructor`, `@Builder`); mostly independent tables with `userId` columns rather than full object relationships.
- `dto/` — request/response DTOs.
- `exception/` — domain exceptions + `GlobalExceptionHandler` (`@RestControllerAdvice`) returning a standard error envelope (`timestamp`, `status`, `error`, `message`).
- `security/` — `SecurityConfig`, `JwtAuthenticationFilter` (runs before `UsernamePasswordAuthenticationFilter`), `JwtTokenProvider`, `CookieService`.
- `config/` — `SecurityConfig`, `CacheConfig` (registers cache names), `WebConfig` (CORS).
- `scheduler/` — `@Component` jobs with `@Scheduled(cron = ...)`: `MonthlyBalanceScheduler` (`0 0 0 1 * ?`), `EstimatesScheduler` (`0 1 0 1 * ?`), `CurrentBalanceScheduler` (`0 5 0 1 * ?`), `ReminderEmailScheduler` (`0 0 9 L * ?`).
- `specification/` — JPA specifications for expense/income filtering.
- `util/` — `Constants` (allowed page sizes, currency codes, status/role enums).
- `validator/` — `RequestValidator` (amount/date/required-field validation).
- `admin/` — admin controllers/services/repositories for master categories, planned expenses, scheduler/cache maintenance endpoints.
- `reports/` — Excel/PDF export and email report services.

**Authentication flow:** `JwtAuthenticationFilter` extracts JWT from the HttpOnly `access_token` cookie (primary) or `Authorization: Bearer` header (fallback). `JwtTokenProvider` validates the signature and requires token type `access`. The subject becomes the Spring Security principal (used as the DB `userId`). Missing roles default to `ROLE_USER`. The JWT signing-key derivation must stay compatible with the central Auth service — do not change it.

**Security config (`SecurityConfig`):** CORS enabled, CSRF disabled, stateless sessions, 401 entry point. `/api/admin/**`, `OPTIONS /**`, and `/actuator/health` are permit-all; `/api/**` and everything else require authentication.

**Cache:** Registered names in `CacheConfig`: `expenseCategories`, `users`, `incomes`, `expenses`, `userExpenseCategories`, `userExpenses`, `monthlyBalances`. Cache entries are process-local and vanish on restart. Mutations must evict related entries (see project-overview.md section 13).

**Configuration:** `application.yml` (base), `application-local.yml` (direct datasource/mail, Vault disabled, local JWT secret), `application-prod.yml` (Spring Cloud Vault import for datasource/JWT/mail). Active profile selects behavior. Never commit concrete secret values.

## 3. Key conventions

- **Money:** `BigDecimal` (precision 10, scale 2). **Dates:** `LocalDate`/`LocalDateTime`. Jackson serializes dates as ISO strings (`write-dates-as-timestamps=false`), e.g. `yyyy-MM-dd'T'HH:mm:ss`.
- **Lombok:** Entities and DTOs use `@Data @NoArgsConstructor @AllArgsConstructor` (and `@Builder` where present). Exclude relationships from `toString`/`equals`/`hashCode` with `@ToString.Exclude`/`@EqualsAndHashCode.Exclude`.
- **IDs:** Strings for external/auth user IDs (`user_id`, length 100); integers for DB surrogate keys (`expensesId`, `incomeId`, etc.).
- **Constructor injection** is preferred for services/controllers; `@Autowired` is also used.
- **Logging:** slf4j (`LoggerFactory.getLogger(Class.class)`); debug for request payloads, info for outcomes, error with stack trace for exceptions.
- **REST:** Controllers use `@RestController` + `@RequestMapping("/api/...")`. Range/month/year list operations use `POST` with a page request body. Responses are typically `ResponseEntity.ok(Map.of(...))` or the domain/DTO object.
- **Validation:** `RequestValidator` validates required fields, amount (non-negative, ≤2 decimals), and date (year 2000–2100). Services throw domain exceptions (`BadRequestException`, `*NotFoundException`, `*Invalid*Exception`) which `GlobalExceptionHandler` maps to 400/404/422/413/500.
- **Status/role conventions:** `A/I` active/inactive, `Y/N` paid/unpaid, `D/L` dark/light theme, `P/C` previous/current income month, `S/H` show/hide, `PENDING/COMPLETED/FAILED/CANCELLED` adjustment status, `REFUND/CASHBACK/REVERSAL` adjustment type. `Constants` holds the allowed sets (`ALLOWED_PAGE_SIZES = {10,20,50,100}`, `VALID_CURRENCY_CODES`, `VALID_INCOME_MONTH_VALUES = {P,C}`, etc.).
- **Cache eviction:** Methods that mutate data are annotated `@CacheEvict(cacheNames = "...", allEntries = true)` for the affected cache(s); reads use `@Cacheable` with a user/date/page key. Keep eviction synchronized with mutations.
- **Transactions:** `@Transactional` on service methods for multi-row mutations and estimate/balance sync operations.
- **JPA relationships:** Mostly lazy `ManyToOne` read-only joins (e.g. `Expense.categoryEntity`) used for server-side sorting; writes go through the foreign-key ID column. `insertable = false, updatable = false` on read-only joins.
- **Timestamps:** `@PrePersist`/`@PreUpdate` set `createdAt`, `lastSeenAt`, `lastUpdateTmstp` to `LocalDateTime.now()` when null.
- **Scheduling:** Cron expressions use server time. Execution order on the 1st: monthly balance snapshot (00:00) → estimates sync (00:01) → current balance update (00:05).
- **Current balance formula:** `previous closing + (previous-month income if incomeMonth=P else current-month income) − current-month net expenses` (net of completed REFUND/CASHBACK/REVERSAL adjustments).
- **Estimates sync:** income estimates are copied to `income` and **preserved**; credit-card estimates are copied to `user_expenses` and **deleted** after sync.
- **Secrets:** Do not log, print, or document JWT secrets, tokens, passwords, or Vault credentials. Bank statement passwords are encrypted and stored in `UserPreferences`; never return or log raw passwords.
- **Admin endpoints:** `/api/admin/**` are permit-all (scheduler run, cache clear). Treat as maintenance endpoints; secure or remove in production.
- **No tests exist.** If adding tests, follow the existing service/controller structure and run via `./mvnw test`.

---

This file was created from the repository's existing documentation (`.github/copilot-instructions/project-overview.md`) and source conventions. If you'd like me to adjust the scope, add coverage for a specific area (e.g., a particular service, scheduler, or API), or incorporate additional details, let me know.