import { useCallback, useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { notificationApi } from '../api/notificationApi'
import { useAuth } from '../hooks/useAuth'

export function AppLayout() {
  const { user, organization, logout, hasRole } = useAuth()
  const navigate = useNavigate()
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const [unreadCount, setUnreadCount] = useState(0)

  const refreshUnread = useCallback(async () => {
    if (!user) return
    try {
      const res = await notificationApi.getUnreadCount()
      setUnreadCount(res.unreadCount)
    } catch {
      // Do not interrupt shell rendering if unread polling fails transiently
    }
  }, [user])

  useEffect(() => {
    if (!user) return
    let cancelled = false
    notificationApi
      .getUnreadCount()
      .then((res) => {
        if (!cancelled) setUnreadCount(res.unreadCount)
      })
      .catch(() => {})

    const handleChanged = () => {
      void refreshUnread()
    }
    window.addEventListener('flowsuite:notifications-changed', handleChanged)
    return () => {
      cancelled = true
      window.removeEventListener('flowsuite:notifications-changed', handleChanged)
    }
  }, [user, refreshUnread])

  const handleLogout = async () => {
    setLoggingOut(true)
    try {
      await logout()
      navigate('/login', { replace: true })
    } finally {
      setLoggingOut(false)
    }
  }

  const closeSidebar = () => setSidebarOpen(false)
  const canViewUsage = hasRole('OWNER', 'ADMIN', 'MANAGER')
  const canManageAdmin = hasRole('OWNER', 'ADMIN')

  return (
    <div className="app-shell">
      {sidebarOpen && (
        <div
          className="sidebar-backdrop"
          onClick={closeSidebar}
          aria-hidden="true"
        />
      )}

      <aside className={`sidebar ${sidebarOpen ? 'sidebar-open' : ''}`}>
        <div className="sidebar-header">
          <div className="brand-row">
            <div className="brand-mark">FS</div>
            <div className="brand-text">
              <span className="brand-name">FlowSuite</span>
              <span className="brand-sub">SaaS Workspace</span>
            </div>
          </div>
          <button
            type="button"
            className="sidebar-close-btn"
            onClick={closeSidebar}
            aria-label="Close navigation menu"
          >
            ✕
          </button>
        </div>

        {organization && (
          <div className="workspace-pill">
            <div className="workspace-pill-top">
              <span className="workspace-label">Workspace</span>
              <span className={`badge badge-plan-${organization.plan.toLowerCase()}`}>
                {organization.plan}
              </span>
            </div>
            <div className="workspace-name" title={organization.name}>
              {organization.name}
            </div>
            <div className="workspace-slug">/{organization.slug}</div>
          </div>
        )}

        <nav className="sidebar-nav" aria-label="Main navigation">
          <div className="nav-section-label">Workspace</div>
          <NavLink
            to="/dashboard"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            Dashboard
          </NavLink>
          <NavLink
            to="/projects"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            Projects
          </NavLink>
          <NavLink
            to="/tasks"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            Tasks
          </NavLink>
          <NavLink
            to="/customers"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            Customers
          </NavLink>
          <NavLink
            to="/team"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            Team
          </NavLink>
          <NavLink
            to="/notifications"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            <span>Notifications</span>
            {unreadCount > 0 && <span className="unread-pill">{unreadCount}</span>}
          </NavLink>

          <div className="nav-section-label">Administration</div>
          {canViewUsage && (
            <NavLink
              to="/usage"
              onClick={closeSidebar}
              className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
            >
              Usage & Limits
            </NavLink>
          )}
          {canManageAdmin && (
            <NavLink
              to="/billing"
              onClick={closeSidebar}
              className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
            >
              Billing & Plans
            </NavLink>
          )}
          {canManageAdmin && (
            <NavLink
              to="/audit-logs"
              onClick={closeSidebar}
              className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
            >
              Audit Logs
            </NavLink>
          )}
          <NavLink
            to="/settings/organization"
            onClick={closeSidebar}
            className={({ isActive }) => `nav-item ${isActive ? 'nav-item-active' : ''}`}
          >
            Organization Settings
          </NavLink>
        </nav>

        <div className="sidebar-footer">
          {user && (
            <div className="user-card">
              <div className="user-avatar">
                {user.fullName.charAt(0).toUpperCase()}
              </div>
              <div className="user-meta">
                <div className="user-name" title={user.fullName}>
                  {user.fullName}
                </div>
                <div className="user-email" title={user.email}>
                  {user.email}
                </div>
                <span className="badge badge-role">{user.role}</span>
              </div>
            </div>
          )}

          <button
            type="button"
            className="btn btn-secondary btn-full"
            onClick={handleLogout}
            disabled={loggingOut}
          >
            {loggingOut ? 'Signing out...' : 'Sign out'}
          </button>
        </div>
      </aside>

      <div className="app-main">
        <header className="topbar">
          <button
            type="button"
            className="menu-toggle-btn"
            onClick={() => setSidebarOpen(true)}
            aria-label="Open navigation menu"
          >
            ☰
          </button>
          <div className="topbar-title">
            {organization ? organization.name : 'FlowSuite'}
          </div>
          <div className="topbar-right">
            <Link to="/notifications" className="bell-link" aria-label="Notifications">
              <span>Alerts</span>
              {unreadCount > 0 && <span className="unread-pill">{unreadCount}</span>}
            </Link>
            {user && <span className="badge badge-role">{user.role}</span>}
          </div>
        </header>

        <main className="app-content">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
