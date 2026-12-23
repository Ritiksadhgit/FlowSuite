import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { parseApiError } from '../api/client'
import { teamApi } from '../api/teamApi'
import { Alert } from '../components/Alert'
import { Pagination } from '../components/Pagination'
import { Spinner } from '../components/Spinner'
import { useAuth } from '../hooks/useAuth'
import type { Role, User } from '../types/auth'
import type { InvitationStatus, PagedResponse, TeamInvitation } from '../types/workspace'
import { formatDate, formatEnumLabel } from '../utils/formatters'

const ROLES: Role[] = ['OWNER', 'ADMIN', 'MANAGER', 'MEMBER']

export function TeamPage() {
  const { user, hasRole } = useAuth()
  const canManageTeam = hasRole('OWNER', 'ADMIN')
  const canViewInvitations = hasRole('OWNER', 'ADMIN', 'MANAGER')

  const [tab, setTab] = useState<'members' | 'invitations'>('members')
  const [membersData, setMembersData] = useState<PagedResponse<User> | null>(null)
  const [roleFilter, setRoleFilter] = useState<Role | ''>('')
  const [activeFilter, setActiveFilter] = useState<'' | 'true' | 'false'>('')
  const [search, setSearch] = useState('')
  const [membersPage, setMembersPage] = useState(0)

  const [invitationsData, setInvitationsData] = useState<PagedResponse<TeamInvitation> | null>(null)
  const [invStatusFilter, setInvStatusFilter] = useState<InvitationStatus | ''>('')
  const [invPage, setInvPage] = useState(0)

  const [loading, setLoading] = useState(true)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)
  const [createdInviteToken, setCreatedInviteToken] = useState<string | null>(null)

  const [inviteOpen, setInviteOpen] = useState(false)
  const [inviteEmail, setInviteEmail] = useState('')
  const [inviteRole, setInviteRole] = useState<Role>('MEMBER')
  const [inviting, setInviting] = useState(false)
  const [inviteError, setInviteError] = useState<string | null>(null)

  const [reloadKey, setReloadKey] = useState(0)

  const loadMembers = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  const loadInvitations = useCallback(() => {
    setReloadKey((k) => k + 1)
  }, [])

  useEffect(() => {
    let cancelled = false
    if (tab === 'members') {
      teamApi
        .listMembers({
          role: roleFilter,
          active: activeFilter === '' ? '' : activeFilter === 'true',
          search,
          page: membersPage,
          size: 10,
        })
        .then((response) => {
          if (!cancelled) {
            setMembersData(response)
            setErrorMessage(null)
          }
        })
        .catch((error) => {
          if (!cancelled) {
            setErrorMessage(parseApiError(error, 'Failed to load team members.').message)
          }
        })
        .finally(() => {
          if (!cancelled) setLoading(false)
        })
    } else if (canViewInvitations) {
      teamApi
        .listInvitations({
          status: invStatusFilter,
          page: invPage,
          size: 10,
        })
        .then((response) => {
          if (!cancelled) {
            setInvitationsData(response)
            setErrorMessage(null)
          }
        })
        .catch((error) => {
          if (!cancelled) {
            setErrorMessage(parseApiError(error, 'Failed to load team invitations.').message)
          }
        })
        .finally(() => {
          if (!cancelled) setLoading(false)
        })
    }
    return () => {
      cancelled = true
    }
  }, [
    tab,
    canViewInvitations,
    roleFilter,
    activeFilter,
    search,
    membersPage,
    invStatusFilter,
    invPage,
    reloadKey,
  ])

  const handleRoleChange = async (memberId: number, role: Role) => {
    setErrorMessage(null)
    try {
      await teamApi.updateMemberRole(memberId, role)
      setSuccessMessage('Member role updated.')
      await loadMembers()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to update member role.').message)
    }
  }

  const handleStatusToggle = async (member: User) => {
    setErrorMessage(null)
    try {
      await teamApi.updateMemberStatus(member.id, !member.active)
      setSuccessMessage(
        `Member "${member.fullName}" ${member.active ? 'deactivated' : 'activated'}.`
      )
      await loadMembers()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Failed to update member status.').message)
    }
  }

  const handleInviteSubmit = async (event: FormEvent) => {
    event.preventDefault()
    setInviteError(null)
    setInviting(true)
    try {
      const created = await teamApi.invite({
        email: inviteEmail.trim(),
        role: inviteRole,
      })
      setCreatedInviteToken(created.inviteToken ?? null)
      setSuccessMessage(`Invitation sent to ${created.email} (${created.role}).`)
      setInviteEmail('')
      setInviteOpen(false)
      setTab('invitations')
      await loadInvitations()
    } catch (error) {
      setInviteError(parseApiError(error, 'Could not create invitation.').message)
    } finally {
      setInviting(false)
    }
  }

  const handleRevoke = async (invitation: TeamInvitation) => {
    if (!window.confirm(`Revoke invitation for ${invitation.email}?`)) return
    setErrorMessage(null)
    try {
      await teamApi.revokeInvitation(invitation.id)
      setSuccessMessage(`Revoked invitation for ${invitation.email}.`)
      await loadInvitations()
    } catch (error) {
      setErrorMessage(parseApiError(error, 'Could not revoke invitation.').message)
    }
  }

  const assignableRoles: Role[] =
    user?.role === 'OWNER' ? ['ADMIN', 'MANAGER', 'MEMBER'] : ['MANAGER', 'MEMBER']

  return (
    <div className="page-container">
      <div className="page-header">
        <div>
          <h1>Team & Invitations</h1>
          <p className="page-subtitle">
            Manage organization members, RBAC roles, and pending invitations.
          </p>
        </div>
        {canManageTeam && (
          <div className="header-actions">
            <button
              type="button"
              className="btn btn-primary"
              onClick={() => {
                setInviteError(null)
                setInviteOpen(true)
              }}
            >
              + Invite Member
            </button>
          </div>
        )}
      </div>

      {errorMessage && (
        <Alert variant="error">
          {errorMessage}{' '}
          {errorMessage.toLowerCase().includes('limit') && canManageTeam && (
            <Link to="/billing" className="text-link">
              Upgrade seats →
            </Link>
          )}
        </Alert>
      )}
      {successMessage && (
        <Alert variant="success">
          <div>{successMessage}</div>
          {createdInviteToken && (
            <div className="dev-token-box">
              <span>Invite link (dev/local preview):</span>
              <code>
                {`${window.location.origin}/accept-invitation?token=${createdInviteToken}`}
              </code>
            </div>
          )}
        </Alert>
      )}

      <div className="tabs-bar">
        <button
          type="button"
          className={`tab-btn ${tab === 'members' ? 'tab-btn-active' : ''}`}
          onClick={() => setTab('members')}
        >
          Team Members
        </button>
        {canViewInvitations && (
          <button
            type="button"
            className={`tab-btn ${tab === 'invitations' ? 'tab-btn-active' : ''}`}
            onClick={() => setTab('invitations')}
          >
            Invitations
          </button>
        )}
      </div>

      {tab === 'members' ? (
        <>
          <div className="filter-bar">
            <div className="form-field">
              <label htmlFor="team-search">Search</label>
              <input
                id="team-search"
                type="text"
                placeholder="Name or email..."
                value={search}
                onChange={(e) => {
                  setSearch(e.target.value)
                  setMembersPage(0)
                }}
              />
            </div>
            <div className="form-field">
              <label htmlFor="team-role-filter">Role</label>
              <select
                id="team-role-filter"
                value={roleFilter}
                onChange={(e) => {
                  setRoleFilter(e.target.value as Role | '')
                  setMembersPage(0)
                }}
              >
                <option value="">All roles</option>
                {ROLES.map((r) => (
                  <option key={r} value={r}>
                    {r}
                  </option>
                ))}
              </select>
            </div>
            <div className="form-field">
              <label htmlFor="team-active-filter">Status</label>
              <select
                id="team-active-filter"
                value={activeFilter}
                onChange={(e) => {
                  setActiveFilter(e.target.value as '' | 'true' | 'false')
                  setMembersPage(0)
                }}
              >
                <option value="">All</option>
                <option value="true">Active</option>
                <option value="false">Inactive</option>
              </select>
            </div>
          </div>

          {loading ? (
            <Spinner label="Loading team members..." />
          ) : !membersData || membersData.content.length === 0 ? (
            <div className="card empty-state">No team members found.</div>
          ) : (
            <>
              <div className="table-wrapper">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Member</th>
                      <th>Role</th>
                      <th>Status</th>
                      <th>Joined</th>
                      {canManageTeam && <th>Actions</th>}
                    </tr>
                  </thead>
                  <tbody>
                    {membersData.content.map((member) => {
                      const isSelf = member.id === user?.id
                      const canEditThisMember =
                        canManageTeam &&
                        !isSelf &&
                        member.role !== 'OWNER' &&
                        !(user?.role === 'ADMIN' && member.role === 'ADMIN')

                      return (
                        <tr key={member.id}>
                          <td>
                            <strong>{member.fullName}</strong>
                            <div className="stat-meta">{member.email}</div>
                          </td>
                          <td>
                            {canEditThisMember ? (
                              <select
                                aria-label={`Role for ${member.fullName}`}
                                className="inline-select"
                                value={member.role}
                                onChange={(e) =>
                                  void handleRoleChange(member.id, e.target.value as Role)
                                }
                              >
                                {assignableRoles.map((r) => (
                                  <option key={r} value={r}>
                                    {r}
                                  </option>
                                ))}
                              </select>
                            ) : (
                              <span className="badge badge-role">{member.role}</span>
                            )}
                          </td>
                          <td>
                            <span
                              className={`badge ${
                                member.active ? 'badge-status-active' : 'badge-status-inactive'
                              }`}
                            >
                              {member.active ? 'Active' : 'Inactive'}
                            </span>
                          </td>
                          <td>{formatDate(member.createdAt)}</td>
                          {canManageTeam && (
                            <td>
                              {canEditThisMember ? (
                                <button
                                  type="button"
                                  className={`btn btn-sm ${
                                    member.active ? 'btn-danger-outline' : 'btn-secondary'
                                  }`}
                                  onClick={() => void handleStatusToggle(member)}
                                >
                                  {member.active ? 'Deactivate' : 'Activate'}
                                </button>
                              ) : (
                                <span className="stat-meta">{isSelf ? 'You' : 'Protected'}</span>
                              )}
                            </td>
                          )}
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>

              <Pagination
                page={membersData.page}
                totalPages={membersData.totalPages}
                totalElements={membersData.totalElements}
                first={membersData.first}
                last={membersData.last}
                onPageChange={setMembersPage}
              />
            </>
          )}
        </>
      ) : (
        <>
          <div className="filter-bar">
            <div className="form-field">
              <label htmlFor="inv-status-filter">Invitation Status</label>
              <select
                id="inv-status-filter"
                value={invStatusFilter}
                onChange={(e) => {
                  setInvStatusFilter(e.target.value as InvitationStatus | '')
                  setInvPage(0)
                }}
              >
                <option value="">All statuses</option>
                <option value="PENDING">Pending</option>
                <option value="ACCEPTED">Accepted</option>
                <option value="REVOKED">Revoked</option>
                <option value="EXPIRED">Expired</option>
              </select>
            </div>
          </div>

          {loading ? (
            <Spinner label="Loading invitations..." />
          ) : !invitationsData || invitationsData.content.length === 0 ? (
            <div className="card empty-state">No team invitations found.</div>
          ) : (
            <>
              <div className="table-wrapper">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Email</th>
                      <th>Role</th>
                      <th>Status</th>
                      <th>Invited By</th>
                      <th>Expires</th>
                      {canManageTeam && <th>Actions</th>}
                    </tr>
                  </thead>
                  <tbody>
                    {invitationsData.content.map((inv) => (
                      <tr key={inv.id}>
                        <td>{inv.email}</td>
                        <td>
                          <span className="badge badge-role">{inv.role}</span>
                        </td>
                        <td>
                          <span className={`badge badge-status-${inv.status.toLowerCase()}`}>
                            {formatEnumLabel(inv.status)}
                          </span>
                        </td>
                        <td>{inv.invitedByName}</td>
                        <td>{formatDate(inv.expiresAt)}</td>
                        {canManageTeam && (
                          <td>
                            {inv.status === 'PENDING' ? (
                              <button
                                type="button"
                                className="btn btn-danger-outline btn-sm"
                                onClick={() => void handleRevoke(inv)}
                              >
                                Revoke
                              </button>
                            ) : (
                              <span className="stat-meta">—</span>
                            )}
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <Pagination
                page={invitationsData.page}
                totalPages={invitationsData.totalPages}
                totalElements={invitationsData.totalElements}
                first={invitationsData.first}
                last={invitationsData.last}
                onPageChange={setInvPage}
              />
            </>
          )}
        </>
      )}

      {inviteOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-panel">
            <div className="modal-header">
              <h2>Invite Team Member</h2>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setInviteOpen(false)}
              >
                Close
              </button>
            </div>

            {inviteError && <Alert variant="error">{inviteError}</Alert>}

            <form className="form-stack" onSubmit={handleInviteSubmit}>
              <div className="form-field">
                <label htmlFor="inv-email">Work Email</label>
                <input
                  id="inv-email"
                  type="email"
                  placeholder="teammate@company.com"
                  value={inviteEmail}
                  onChange={(e) => setInviteEmail(e.target.value)}
                  required
                />
              </div>

              <div className="form-field">
                <label htmlFor="inv-role">Workspace Role</label>
                <select
                  id="inv-role"
                  value={inviteRole}
                  onChange={(e) => setInviteRole(e.target.value as Role)}
                >
                  {assignableRoles.map((r) => (
                    <option key={r} value={r}>
                      {r}
                    </option>
                  ))}
                </select>
              </div>

              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setInviteOpen(false)}
                >
                  Cancel
                </button>
                <button type="submit" className="btn btn-primary" disabled={inviting}>
                  {inviting ? 'Sending...' : 'Send Invitation'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}
