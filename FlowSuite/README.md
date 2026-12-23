# FlowSuite Backend (Spring Boot 4.2.0 / Java 25 / MySQL 8)

Multi-Tenant SaaS Workspace Platform backend implementing strict tenant isolation, JWT authentication, RBAC (`OWNER`, `ADMIN`, `MANAGER`, `MEMBER`), workspace CRUD, Stripe Test Mode billing, usage tracking, audit logging, and notifications/email delivery.

## Architecture (`com.flowsuite`)

- `config` — Security/CORS, JPA auditing & scheduling, async notification executor, usage tracking interceptor, typed configuration properties (`JwtProperties`, `StripeProperties`, `MailProperties`)
- `controller` — REST endpoints under `/api/v1/*` (`Auth`, `Organization`, `Project`, `Task`, `Customer`, `Team`, `Billing`, `Usage`, `Audit`, `Notification`, `Health`)
- `service` — Transactional business logic, idempotent Stripe webhook processing, buffered concurrent API quota tracking, resilient `REQUIRES_NEW` audit logging, async email & in-app notification dispatch
- `repository` — Tenant-scoped Spring Data JPA queries against MySQL 8 (`H2` in MySQL compatibility mode for tests)
- `entity`, `dto`, `enums`, `security`, `exception`, `util` — Domain entities, Java record DTOs, JWT & `TenantContext` enforcement, centralized `GlobalExceptionHandler`, `PlanLimitPolicy`, `SortValidationUtil`

## Environment Configuration

Copy `.env.example` and configure environment variables before running against MySQL 8:

- Database: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (database: `flowsuite_db`)
- Security: `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `FRONTEND_BASE_URL`
- Stripe Test Mode: `STRIPE_SECRET_KEY`, `STRIPE_PUBLISHABLE_KEY`, `STRIPE_WEBHOOK_SECRET`, optional price IDs
- SMTP Mail: `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`, `MAIL_ENABLED`

## Build & Verification

```bash
mvn clean compile
mvn clean test
mvn package
```
