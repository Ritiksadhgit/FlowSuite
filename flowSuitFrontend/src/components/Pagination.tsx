interface PaginationProps {
  page: number
  totalPages: number
  totalElements: number
  first: boolean
  last: boolean
  onPageChange: (nextPage: number) => void
}

export function Pagination({
  page,
  totalPages,
  totalElements,
  first,
  last,
  onPageChange,
}: PaginationProps) {
  if (totalPages <= 1 && totalElements === 0) {
    return null
  }

  return (
    <div className="pagination-bar">
      <span className="pagination-meta">
        Page {totalPages === 0 ? 0 : page + 1} of {Math.max(1, totalPages)} ({totalElements}{' '}
        {totalElements === 1 ? 'record' : 'records'})
      </span>
      <div className="pagination-actions">
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={first || page <= 0}
          onClick={() => onPageChange(page - 1)}
        >
          Previous
        </button>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={last || page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
        >
          Next
        </button>
      </div>
    </div>
  )
}
