import type { ReactNode } from 'react'

interface AuthLayoutProps {
  title: string
  subtitle: string
  children: ReactNode
}

export function AuthLayout({ title, subtitle, children }: AuthLayoutProps) {
  return (
    <div className="auth-shell">
      <aside className="auth-brand-panel">
        <div className="auth-brand-header">
          <div className="brand-mark">FS</div>
          <div>
            <div className="brand-name">FlowSuite</div>
            <div className="brand-tag">Multi-Tenant SaaS Workspace</div>
          </div>
        </div>

        <div className="auth-brand-copy">
          <h1>One secure workspace for projects, teams, and clients.</h1>
          <p>
            Built with tenant-isolated data boundaries, role-based access
            control, and plan-aware resource governance.
          </p>
        </div>

        <ul className="auth-feature-list">
          <li>
            <strong>Strict Tenant Isolation</strong>
            <span>Organization context resolved exclusively from signed JWTs.</span>
          </li>
          <li>
            <strong>Role-Based Permissions</strong>
            <span>Fine-grained OWNER, ADMIN, MANAGER, and MEMBER controls.</span>
          </li>
          <li>
            <strong>Transparent Plan Tiers</strong>
            <span>Free (₹0), Starter (₹499), and Professional (₹999) plans.</span>
          </li>
        </ul>
      </aside>

      <main className="auth-form-panel">
        <div className="auth-card">
          <div className="auth-card-header">
            <h2>{title}</h2>
            <p>{subtitle}</p>
          </div>
          {children}
        </div>
      </main>
    </div>
  )
}
