# FlowSuite 🚀
### Multi-Tenant SaaS Project Management Platform

FlowSuite is a full-stack SaaS application that helps organizations manage projects, tasks, customers, teams, subscriptions, and business activities from a single workspace.

## ✨ Features

- **Authentication:** JWT-based login, registration and secure password hashing.
- **Organization Management:** Multi-tenant workspace architecture.
- **Team Management:** Member invitations, roles and permissions.
- **Project Management:** Create, update and manage projects.
- **Task Management:** Assign tasks and track their status.
- **Customer Management:** Manage customer information.
- **Subscription & Billing:** FREE, STARTER, PROFESSIONAL and ENTERPRISE plans with Stripe integration.
- **Usage Dashboard:** Track API usage and plan limits.
- **Audit Logs:** Maintain records of workspace activities.
- **Notifications:** In-app notifications and email integration.
- **Role-Based Access Control:** OWNER, ADMIN, MANAGER and MEMBER.

## 🛠️ Tech Stack

| Layer | Technologies |
|---|---|
| Frontend | React, TypeScript, Vite |
| Backend | Java 25, Spring Boot 4.2.0 |
| Database | MySQL 8 |
| Security | Spring Security, JWT, BCrypt |
| ORM | Spring Data JPA, Hibernate |
| Payments | Stripe |
| Email | Spring Boot Mail |
| Build Tools | Maven, npm |
| Deployment | Docker, Nginx |

## 📁 Project Structure

```text
FlowSuite/
├── FlowSuite/              # Spring Boot Backend
│   ├── src/
│   ├── Dockerfile
│   ├── pom.xml
│   ├── .env.example
│   └── README.md
│
├── flowSuitFrontend/       # React Frontend
│   ├── src/
│   ├── Dockerfile
│   ├── nginx.conf
│   ├── package.json
│   └── .env.example
│
└── README.md
```

## ⚙️ Prerequisites

- Java 25
- Maven
- Node.js and npm
- MySQL 8
- Git

## 🚀 Getting Started

### 1. Clone Repository

```bash
git clone YOUR_GITHUB_REPOSITORY_URL
cd FlowSuite
```

### 2. Backend Setup

```bash
cd FlowSuite
```

Configure the required environment variables using `.env.example` as a reference.

Important variables:

```env
SERVER_PORT=8086
DB_URL=jdbc:mysql://localhost:3306/flowsuite_db?createDatabaseIfNotExist=true
DB_USERNAME=root
DB_PASSWORD=your_mysql_password
JWT_SECRET=your_strong_secret
```

Start the backend:

```bash
mvn clean install
mvn spring-boot:run
```

Backend URL: `http://localhost:8086`

Health endpoint: `/api/v1/health`

### 3. Frontend Setup

Open another terminal:

```bash
cd flowSuitFrontend
npm install
npm run dev
```

Frontend URL: `http://localhost:5173`

For local development, configure `VITE_API_PROXY_TARGET` if the backend runs on a different port.

## 🔐 Optional Integrations

Configure these environment variables when using external services:

- Stripe: `STRIPE_SECRET_KEY`, `STRIPE_PUBLISHABLE_KEY`, `STRIPE_WEBHOOK_SECRET`
- Email: `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`
- Frontend URL: `FRONTEND_BASE_URL`
- Production CORS: `CORS_ALLOWED_ORIGINS`

Never commit real credentials or `.env` files.

## 🧪 Verification

Backend:

```bash
mvn clean compile
mvn clean test
```

Frontend:

```bash
npm run lint
npm run build
```

**Last reported verification:**
- Backend: 91 tests passed.
- Frontend: Lint passed.
- Frontend production build passed.

## 🏗️ Architecture

React frontend communicates with the Spring Boot backend through REST APIs. Spring Security and JWT handle authentication and authorization. MySQL stores application data, while organization-based tenant isolation protects workspace information.

## 👨‍💻 Developer

**Ritik Sadh**

B.Tech Computer Science & Engineering

GitHub: https://github.com/Ritiksadhgit

LinkedIn: https://linkedin.com/in/ritik-sadh-115684293

---

*FlowSuite — One workspace. Complete control.*
