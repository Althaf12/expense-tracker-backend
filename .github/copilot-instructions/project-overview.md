# ExpenseTracker Backend - Project Instructions

This file is the implementation and maintenance guide for the ExpenseTracker backend. It describes source conventions and runtime behavior. Never copy secret values from local or production configuration into code, commits, documentation, prompts, or logs.

## 1. Project identity and stack

- **Artifact:** `ExpenseTracker`, version `0.0.1-SNAPSHOT`
- **Java:** 20
- **Framework:** Spring Boot 3.2.0
- **Build:** Maven; wrapper scripts are `mvnw` and `mvnw.cmd`
- **Base package:** `com.expensetracker`
- **Application entry:** `src/main/java/com/expensetracker/ExpenseTrackerApplication.java`
- **Main server port:** `8081`
- **Database:** MySQL through Spring Data JPA/JDBC
- **Schema management:** `spring.jpa.hibernate.ddl-auto=none`; there are no project migration files. Schema changes must be coordinated externally.
- **Security:** Spring Security, JWT access tokens, HttpOnly cookies
- **Scheduling:** Spring `@Scheduled` jobs enabled by `@EnableScheduling`
- **Cache:** Spring in-memory `ConcurrentMapCacheManager`
- **Exports:** Apache POI XLSX and OpenPDF
- **Bank statements:** Apache PDFBox/HDFC parser and multipart import
- **Email:** Spring Mail
- **Secrets/configuration:** Spring Cloud Vault plus profile/environment property overrides

Primary build dependencies are in `pom.xml`: Spring Web, JPA, JDBC, Security, MySQL, Lombok, JWT 0.12.3, Mail, Spring Cloud Vault 4.1.1, POI 5.2.5, OpenPDF 1.3.35, and PDFBox 2.0.31.

## 2. Source layout

```text
src/main/java/com/expensetracker/
  ExpenseTrackerApplication.java
  admin/
    controller/  # master categories, planned expenses, scheduler/cache admin
    dto/
    model/
    repository/
    service/
  config/        # security, CORS, cache
  controller/    # main REST controllers
  dto/           # request/response and analytics/import DTOs
  exception/     # domain exceptions and global handler
  model/         # JPA entities
  reports/
    controller/
    dto/
    service/
  repository/    # Spring Data JPA repositories
  scheduler/     # recurring jobs
  security/      # JWT, cookie, authenticated principal
  service/       # business logic
  specification/ # expense/income JPA specifications
  util/
  validator/
src/main/resources/
  application.yml
  application-local.yml
  application-prod.yml
.github/workflows/backend-ci.yml
```

Generated and IDE/build directories (`target/`, `.idea/`, `.settings/`) are not source of truth.

## 3. Conventions

- REST controllers live in `@RestController` classes and use `/api/...` paths.
- Domain mutations belong in `@Service` classes; persistence belongs in repository interfaces.
- Use `BigDecimal` for money and `LocalDate`/`LocalDateTime` for dates.
- IDs are generally strings for external/auth user IDs and integers/longs for database IDs.
- Lombok `@Data`, `@Builder`, `@NoArgsConstructor`, and `@AllArgsConstructor` are used heavily.
- Range/month/year operations generally use `POST`.
- Cache mutation methods evict stale entries; cache reads use a user/date/page key.
- JPA entities are mostly independent tables with `userId` columns, not full object relationships.
- `@Transactional` is used for multi-row mutations and estimate/balance sync operations.
- Status conventions include:
  - `A/I`: active/inactive
  - `Y/N`: paid or unpaid
  - `D/L`: dark/light theme
  - `P/C`: previous/current income month
  - `S/H`: show/hide information
  - `PENDING/COMPLETED/FAILED/CANCELLED`: adjustment status
  - `REFUND/CASHBACK/REVERSAL`: adjustment type
- Jackson timestamps are not serialized as numeric timestamps; use ISO date/date-time representations.

## 4. Authentication and security

### Filter chain

`SecurityConfig` enables CORS, disables CSRF, and uses stateless sessions.

- `OPTIONS /**`: permitted
- `/actuator/health`: permitted
- `/api/admin/**`: permitted without JWT
- `/api/**`: authenticated
- All other requests: authenticated
- `JwtAuthenticationFilter` runs before `UsernamePasswordAuthenticationFilter`
- Authentication entry responses use HTTP `401`

The admin endpoints are intentionally not JWT-protected in the current configuration. Preserve this behavior unless intentionally changing security.

### JWT

`JwtTokenProvider` validates central Auth-service JWTs.

- Primary token source: HttpOnly `access_token` cookie
- Header fallback: `Authorization: Bearer <token>`
- Refresh cookie name: `refresh_token`
- Token must have type `access`
- The user ID is taken from the subject claim and used as the Spring Security principal
- Existing JWT roles are normalized to `ROLE_*`
- If no roles exist, use `ROLE_USER`
- JWT key derivation tries Base64 first, then raw UTF-8, and applies SHA-256 for short raw secrets
- The JWT signing key logic must remain compatible with the Auth service

Do not log, print, or document the JWT secret or token values.

### CORS

`WebConfig` uses `app.cors.allowed-origins` as a comma-separated list.

- Wildcard or empty origin configuration disables credentialed CORS
- Credentialed CORS uses allowed-origin patterns
- Allowed methods: `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS`, `HEAD`
- Exposed headers: `Authorization`, `Content-Type`
- CORS max age: 3600 seconds

## 5. Configuration

### Common configuration keys

`application.yml` defines:

- `spring.application.name`
- `spring.jackson.serialization.write-dates-as-timestamps=false`
- `spring.jpa.hibernate.ddl-auto=none`
- `spring.jpa.show-sql`
- `spring.jpa.properties.hibernate.format_sql`
- `spring.datasource.driver-class-name`
- `server.port`

### Profile/configuration keys

The local and production profiles may provide these property names:

- `spring.datasource.url`
- `spring.datasource.username`
- `spring.datasource.password`
- `spring.cloud.vault.uri`
- `spring.cloud.vault.authentication`
- `spring.cloud.vault.app-role.role-id`
- `spring.cloud.vault.app-role.secret-id`
- `spring.cloud.vault.fail-fast`
- `spring.cloud.vault.kv.enabled/backend/default-context/profiles-separator`
- `spring.mail.host/port/username/password`
- `spring.mail.properties.mail.smtp.auth`
- `spring.mail.properties.mail.smtp.starttls.enable/required`
- `jwt.secret`
- `jwt.expiration`
- `jwt.access-token.expiration`
- `jwt.refresh-token.expiration`
- `jwt.issuer`
- `app.cookie.domain`
- `app.cookie.secure`
- `app.bank-statement.encryption-key`
- `app.cors.allowed-origins`
- `app.cors.allow-credentials`
- `app.allowed-redirect-domains`
- `google.client-id`
- `google.client-secret`

Environment variables in the production/local setup correspond to profile property names, including Google OAuth values and Vault AppRole values. Never add concrete values to this file.

The local profile uses a direct datasource/mail setup. Production uses Spring Cloud Vault as a configuration import and environment-backed Vault credentials.

## 6. Core JPA entities

### `User`

Table: `users`

- `userId`
- `email`: recipient email address stored in the `email` column
- `status`: active/inactive
- `lastSeenAt`
- `createdAt`
- `currentClosingBalance`

### `Expense`

Table: `expenses`

- `expensesId`
- `userId`
- `expenseName`
- `expenseAmount`
- `userExpenseCategoryId`
- optional lazy `categoryEntity` relationship to `UserExpenseCategory`
- `lastUpdateTmstp`
- `expenseDate`

### `Income`

Table: `income`

- `incomeId`
- `userId`
- `source`
- `amount`
- `receivedDate`
- `lastUpdateTmstp`
- `month`
- `year`

### `IncomeEstimates`

Table: `income_estimates`

- `incomeEstimatesId`
- `userId`
- `source`
- `amount`
- `receivedDate`
- `lastUpdateTmstp`
- `month`
- `year`

### `ExpenseAdjustment`

Table: `expense_adjustments`

- `expenseAdjustmentsId`
- `expensesId`
- `userId`
- `adjustmentType`
- `adjustmentAmount`
- `adjustmentReason`
- `adjustmentDate`
- `status`
- `createdAt`
- `lastUpdateTmstp`

### `MonthlyBalance`

Table: `monthly_balance`

- `id`
- `userId`
- `year`
- `month`
- `openingBalance`
- `closingBalance`
- `createdTmstp`

### `UserExpenseCategory`

Table: `user_expense_category`

- `userExpenseCategoryId`
- `userId`
- `userExpenseCategoryName`
- `lastUpdateTmstp`
- `status`

### `UserExpenses`

Table: `user_expenses`

- `userExpensesId`
- `userId`
- `userExpenseName`
- `userExpenseCategoryId`
- `amount`
- `paid`: `Y/N`
- `lastUpdateTmstp`
- `status`

### `UserExpensesEstimates`

Table: `user_expenses_estimates`

- `userExpensesEstimatesId`
- `userId`
- `userExpenseName`
- `userExpenseCategoryId`
- `amount`
- `lastUpdateTmstp`
- `status`: `A/I`

### `UserCreditCardEstimates`

Table: `user_credit_card_estimates`

- `userCreditCardEstimatesId`
- `userId`
- `cardName`
- `expenseName`
- `amount`
- `lastUpdateTmstp`

### `UserPreferences`

Table: `user_preferences`

- `userPreferencesId`
- `userId`; unique per user
- `fontSize`
- `currencyCode`
- `theme`: `D/L`
- `lastUpdateTmstp`
- `incomeMonth`: `P/C`
- `showHideInfo`: `S/H`
- `bankStatementPassword`: encrypted in application logic

### Admin entities

- `ExpenseCategory`: master expense category ID, name, and update timestamp
- `PlannedExpenses`: planned expense ID, name, category, amount, and update timestamp

## 7. DTO and service areas

Key request/response DTO groups:

- Expenses: `ExpenseRequest`, `ExpenseResponse`, `ExpenseDeleteRequest`, `ExpensePageRequest`
- Income: `IncomeRequest`, `IncomeUpdateRequest`, `IncomeDeleteRequest`, `IncomePageRequest`
- Estimates: `IncomeEstimatesRequest/Response`, `UserExpensesEstimatesRequest/Response`, `UserCreditCardEstimatesRequest/Response`
- Categories: `UserExpenseCategoryRequest/Response`
- Planned recurring expenses: `UserExpensesRequest/Response`
- Balances: `MonthlyBalanceUpdateRequest`
- Adjustments: `ExpenseAdjustmentRequest/Response`
- Users: `UserRequest/Response`
- Reports: `ExportRequest/Response`, `EmailExportRequest`
- Analytics: `AnalyticsSummary`, `CategoryAnalyticsSummary`
- Bank imports: `BankStatementTransactionDTO`, `BankStatementImportResult`

## 8. REST API reference

All routes below are prefixed from their controller mapping. Most non-admin routes require authentication.

### Health

- `GET /api/health`

### Expenses

Base: `/api/expense`

- `POST /all`
- `POST /range`
- `POST /month`
- `POST /year`
- `POST /total/month`
- `POST /add`
- `POST /delete`
- `PUT /update`
- `POST /import/hdfc` with `multipart/form-data`

Expense range/page requests support `ExpensePageRequest`. Deletes use `ExpenseDeleteRequest`. Responses include expense category context where available.

The HDFC import accepts a PDF and optional statement password fields. It returns imported, skipped, and error counts plus transaction details. PDF passwords must remain in request/runtime memory and must not be logged.

### Income

Base: `/api/income`

- `POST /add`
- `POST /range`
- `POST /month`
- `POST /year`
- `POST /delete`
- `DELETE /{incomeId}`
- `PUT /update`

### Expense adjustments

Base: `/api/expense-adjustment`

- `DELETE /{userId}/{adjustmentId}`
- `GET /{userId}/{adjustmentId}`
- `GET /user/{userId}`
- `GET /expense/{userId}/{expenseId}`
- `POST /range`
- `GET /total/expense/{expenseId}`
- `GET /total/month/{userId}/{year}/{month}`
- `GET /page-sizes`
- A create/update route is implemented by the controller as a POST/PUT-style operation; inspect `ExpenseAdjustmentController.java` for the exact request shape before changing it.

Adjustments can be pending, completed, failed, or cancelled. Total and net-expense calculations include only completed adjustments.

### Analytics

Base: `/api/analytics`

- `POST /expenses/range`
- `POST /expenses/month`
- `POST /expenses/year`
- `POST /incomes/range`
- `POST /incomes/month`
- `POST /incomes/year`
- `POST /summary/range`
- `POST /summary/month`
- `POST /summary/year`
- `POST /categories/range`
- `POST /categories/month`
- `POST /categories/year`

Analytics summaries cover totals and category breakdowns for user-selected periods.

### Monthly balance

Base: `/api/monthly-balance`

- `GET /all`
- `PUT /update`
- `POST /generate`
- `POST /generate/{userId}`
- `GET /previous`

The snapshot calculation uses opening/closing balances, income, expenses, and completed adjustment totals.

### Users

Base: `/api/user`

- `POST ""` create or update the user
- `POST /logout`
- `DELETE /{userId}`
- `GET /{userId}`
- `GET /{userId}/current-balance`

User creation may initialize defaults, including preferences and categories. Deleting a user should cascade through application service cleanup for related user data.

### Income estimates

Base: `/api/income-estimates`

- `GET /{userId}`
- `GET /{userId}/{month}/{year}`
- `POST /{userId}`
- `PUT /{userId}/{id}`
- `DELETE /{userId}/{id}`

### User expense categories

Base: `/api/user-expense-category`

- `GET /{userId}`
- `GET /{userId}/active`
- `POST /{userId}`
- `PUT /{userId}/{id}`
- `DELETE /{userId}/{id}`
- `POST /{userId}/copy-master`
- `POST /{userId}/id`

Category deletion is prevented if category data is still referenced by expenses or recurring/user estimate data.

### Recurring user expenses

Base: `/api/user-expenses`

- `GET /{userId}`
- `GET /{userId}/active`
- `POST /{userId}`
- `PUT /{userId}/{id}`
- `DELETE /{userId}/{id}`

### Recurring expense estimates

Base: `/api/user-expenses-estimates`

- `GET /{userId}`
- `GET /{userId}/active`
- `POST /{userId}`
- `PUT /{userId}/{id}`
- `DELETE /{userId}/{id}`

### Credit card estimates

Base: `/api/user-credit-card-estimates`

- `GET /{userId}`
- `POST /{userId}`
- `PUT /{userId}/{id}`
- `DELETE /{userId}/{id}`

### Preferences

Base: `/api/user/preferences`

- `POST ""`
- `GET /{userId}`

Preferences include font size, currency, theme, income-month basis, show/hide setting, and an encrypted bank statement password field.

### Reports

Base: `/api/reports`

- `GET /expenses/excel`
- `GET /expenses/pdf`
- `GET /income/excel`
- `GET /income/pdf`
- `GET /all/excel`
- `GET /all/pdf`
- `POST /export`
- `POST /expenses/email`
- `POST /income/email`
- `POST /all/email`
- `POST /email`

Report services generate XLSX/PDF output and optionally email attachments. Email requests require a target address and report parameters.

### Admin master categories

Base: `/api/admin/expense-category`

- `POST /add`
- `GET /all`
- `DELETE /{id}`
- `PUT /update`

### Admin planned expenses

Base: `/api/admin/planned-expenses`

- `GET ""`
- `GET /{id}`
- `POST ""`
- `PUT /{id}`
- `DELETE /{id}`
- `POST /{userId}/copyMaster`

CopyMaster copies planned expenses into the target user's recurring expense configuration.

### Admin schedulers

Base: `/api/admin/scheduler`

- `POST /run-estimates-sync`
- `POST /run-current-balance-update`
- `POST /run-cycle-reminder-emails`

These are maintenance endpoints and are public because `/api/admin/**` is permit-all in the current security configuration.
The reminder endpoint sends to the email address stored on each `users.email` row. Rows without an email are skipped and counted as failed.

### Admin cache

Base: `/api/admin/cache`

- `POST /clear-all`

## 9. Scheduler behavior

The server time zone is used unless explicitly configured.

| Job | Cron | Behavior |
|---|---|---|
| `MonthlyBalanceScheduler` | `0 0 0 1 * ?` | Creates the previous month monthly balance snapshot |
| `EstimatesScheduler` | `0 1 0 1 * ?` | Copies expense, income, and credit-card estimates |
| `CurrentBalanceScheduler` | `0 5 0 1 * ?` | Updates current closing balances for all users |
| `ReminderEmailScheduler` | `0 0 9 L * ?` | Sends month-end reminder emails at 09:00 on the last day |

Execution order is monthly snapshot, estimates sync, current balance update.

Reminder behavior:

- Recipient source: `User.email`, not `User.userId`.
- The scheduler loads all users and sends to each nonblank `email` value.
- Missing email values are skipped and reported in the failed count.
- The reminder date passed to the email template is tomorrow from the scheduler/admin execution date.

### Estimates sync

`EstimatesScheduler` executes:

1. Sync expense estimates to recurring `user_expenses`
2. Sync income estimates to `income`
3. Sync credit-card estimates to `user_expenses`
4. Delete/cleanup completed credit-card estimate rows as designed

Income estimates are preserved after copying. Credit-card estimates are deleted after successful sync.

For tombstone and cleanup passes, active recurring expenses in removed categories should be made inactive rather than blindly deleting source rows. Preserve this behavior when modifying estimate sync.

### Current balance calculation

`incomeMonth = P` (previous month), default:

`previous closing + previous month income - current month net expenses`

`incomeMonth = C` (current month):

`previous closing + current month income - current month net expenses`

Net expenses subtract completed `REFUND`, `CASHBACK`, and `REVERSAL` adjustments.

## 10. Monthly balance flow

A monthly snapshot should:

1. Determine the previous month and year.
2. Read the previous period opening/closing balance.
3. Sum income for the period.
4. Sum gross expenses for the period.
5. Subtract completed expense adjustments.
6. Store opening and closing balances.
7. Evict relevant `monthlyBalances` and `users` cache entries.

The balance update service should handle missing preferences and missing prior rows safely and preserve zero balance defaults.

## 11. Expense adjustment flow

1. Validate adjustment type, status, amount, date, and referenced expense.
2. Adjustment amount cannot exceed the original expense amount.
3. Save the adjustment and audit timestamps.
4. Evict expense-related cache entries.
5. Analytics and balance calculations include only `COMPLETED` adjustments.
6. Range and monthly totals are calculated from adjustment date/expense period.

## 12. Bank statement import flow

1. Receive HDFC PDF plus optional password.
2. Use stored or supplied encryption/password configuration to resolve the PDF password.
3. Parse PDF text with PDFBox/HDFC parser rules.
4. Map transactions to `BankStatementTransactionDTO`.
5. De-duplicate or classify import transactions as implemented.
6. Create income/expense records in a `@Transactional` operation.
7. Return `BankStatementImportResult`.

The password field is encrypted with an application encryption key and stored only in `UserPreferences` where supported. Never return or log raw bank statement passwords.

## 13. Cache

Registered in-memory cache names:

- `expenseCategories`
- `users`
- `incomes`
- `expenses`
- `userExpenseCategories`
- `userExpenses`
- `monthlyBalances`

Cache eviction must be kept synchronized with mutations:

- Expense/adjustment mutation: evict expense and dependent analytics-related entries
- Income mutation: evict income and balance/current-balance entries
- Category mutation: evict category, recurring expense, and expense entries
- Recurring expense mutation: evict recurring expenses and expenses
- Balance mutation: evict monthly balances and users
- Estimates sync: evict relevant recurring expense, income, expense, and user entries

Cache entries are process-local and disappear on restart.

## 14. Repository behavior

Spring Data JPA repositories are the persistence boundary.

Notable capabilities:

- Expense and income repositories implement `JpaSpecificationExecutor`
- Expense/income pagination and date-range lookup methods exist
- Monthly balances support latest, exact month, and descending pagination
- Adjustment repositories sum completed adjustments and delete by user/expense
- Estimate repositories provide distinct-user queries for scheduler synchronization
- Category repositories support case-insensitive lookup and cleanup/deletion
- Bulk category deletion and modification operations use `@Modifying`/`@Transactional`
- Schema foreign keys are not relied on for every relationship; application service methods perform cleanup

## 15. Exception handling

`GlobalExceptionHandler` uses `@RestControllerAdvice`.

Standard response:

```json
{
  "timestamp": "ISO_LOCAL_DATE_TIME",
  "status": 400,
  "error": "Reason Phrase",
  "message": "Human-readable message"
}
```

Mappings:

- Validation, bad request, illegal argument: `400`
- Missing resource: `404`
- Bank statement processing: `422`
- Upload larger than configured limit: `413`
- Unexpected server failure: `500`

Dedicated exception classes cover users, categories, expenses, income, estimates, adjustments, balances, invalid values, and bank processing.

Do not expose exception stack traces or credential/configuration values in API responses.

## 16. Reports

The report package supports:

- Expense Excel/PDF
- Income Excel/PDF
- Combined Excel/PDF
- Generic export request
- Email export

Report export must preserve date/month/year filters and user ownership. Attachments should use the response content type/file name supplied by the report service. Email failures are handled as service errors rather than silently reported as success.

## 17. CI and deployment

GitHub Actions workflow: `.github/workflows/backend-ci.yml`

- Trigger: push to `main`
- Runner: self-hosted
- Deployment directory: `/opt/expense-tracker-backend`
- Build command: `mvn clean package -DskipTests`
- Restart command: `sudo systemctl restart expense-tracker-backend`
- The workflow pulls as the `expensetracker` system user
- Test execution is not present in the current workflow

There is no Dockerfile or Docker Compose configuration. No standalone migration runner or SQL migration folder is present.

## 18. Testing and validation

There is currently no `src/test` source tree.

Minimum validation for changes:

1. Run `./mvnw.cmd clean package -DskipTests` on Windows or `./mvnw clean package -DskipTests` on Unix-compatible shells.
2. Add targeted tests before major new business behavior.
3. For API changes, verify route, HTTP method, auth behavior, request DTO, response shape, cache eviction, and exception mapping.
4. For balance/scheduler changes, verify month boundaries and `P/C` preference behavior.
5. For estimate sync changes, verify insert/update/inactive/tombstone behavior.
6. For adjustment changes, verify amount limits and completed-adjustment totals.
7. For report changes, verify file format, data filters, and attachment filename.

## 19. Safe change checklist

- Confirm the external database schema supports the change.
- Preserve user ownership on every repository query and mutation.
- Add/update cache evictions next to mutations.
- Use `@Transactional` for multi-record operations.
- Preserve JWT key derivation compatibility.
- Do not alter `ddl-auto=none` assumptions without an external migration plan.
- Keep `/api/admin/**` security implications visible; do not accidentally expose admin operations through new public routes.
- Never commit datasource passwords, JWT secrets, Vault credentials, Google OAuth secrets, mail credentials, cookie secrets, bank statement passwords, or encryption keys.
- Do not log partial or full sensitive values; mask only non-secret operational metadata.
- Update this instructions file when adding routes, schedulers, entities, configuration keys, or deployment behavior.
