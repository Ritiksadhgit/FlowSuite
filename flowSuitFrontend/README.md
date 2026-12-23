# FlowSuite Frontend (React + TypeScript + Vite)

Frontend workspace client for the FlowSuite Multi-Tenant SaaS Platform.

## Scripts

```bash
npm install
npm run dev      # Starts Vite dev server at http://localhost:5173 (proxies /api -> http://localhost:8086 by default; override with VITE_API_PROXY_TARGET)
npm run lint     # Runs ESLint checks
npm run build    # Type-checks (tsc --noEmit) and builds production bundle into dist/
```

## Implemented Modules

- Authentication: Login, Organization Registration, Forgot Password, Reset Password, Public Team Invitation Acceptance (`/accept-invitation`)
- Workspace Dashboard (`/dashboard`) backed by live `/api/v1/usage/dashboard` and `/api/v1/notifications/unread-count`
- Projects (`/projects`) & Tasks (`/tasks`) with tenant-scoped CRUD, assignment, status transitions, and plan-limit enforcement
- Customers (`/customers`) CRM directory with search, status filtering, and RBAC controls
- Team & Invitations (`/team`) with member role/status management, invitation issuance, and revocation
- Subscription & Billing (`/billing`, `/billing/success`, `/billing/cancel`) with plan catalog, Stripe Checkout session launch, plan switching, cancellation/reactivation, and invoice history
- Usage Analytics (`/usage`) & Audit Logs (`/audit-logs`) with filters and pagination
- In-App Notifications & Preferences (`/notifications`) with live unread badge
- Organization Settings (`/settings/organization`)
