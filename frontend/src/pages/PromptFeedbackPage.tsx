import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { listCustomPromptFeedback, type PromptFeedbackListItem } from '../api'
import { useLanguage } from '../LanguageContext'

function formatModelLabel(modelUsed?: string | null, modelRole?: string | null, t?: (key: string) => string): string {
  if (!modelUsed?.trim()) {
    return '-'
  }
  if (!t || !modelRole?.trim()) {
    return modelUsed
  }
  const roleLabel =
    modelRole === 'translation'
      ? t('aiModelRoleTranslation')
      : modelRole === 'analysis'
        ? t('aiModelRoleAnalysis')
        : modelRole
  return `${modelUsed} (${roleLabel})`
}

export function PromptFeedbackPage() {
  const { t } = useLanguage()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [rows, setRows] = useState<PromptFeedbackListItem[]>([])
  const [page, setPage] = useState(0)
  const [pageSize] = useState(10)
  const [totalPages, setTotalPages] = useState(0)
  const [totalItems, setTotalItems] = useState(0)
  const navigate = useNavigate()

  useEffect(() => {
    const load = async () => {
      try {
        setLoading(true)
        setError(null)
        const data = await listCustomPromptFeedback(page, pageSize)
        setRows(data.items)
        setTotalPages(data.totalPages)
        setTotalItems(data.totalItems)
      } catch (err) {
        console.error(err)
        setError(t('feedbackPageLoadFailed'))
      } finally {
        setLoading(false)
      }
    }
    void load()
  }, [t, page, pageSize])

  const renderedRows = useMemo(() => {
    return rows.map((row) => {
      const createdAt = row.createdAt ? new Date(row.createdAt) : null
      const createdAtLabel =
        createdAt && !Number.isNaN(createdAt.getTime())
          ? createdAt.toLocaleString()
          : t('feedbackPageUnknownTime')
      const verdictLabel =
        row.verdict === 'GOOD' ? t('feedbackGood') : t('feedbackNeedsImprovement')
      const reasonLabels = row.reasonTags.map((tag) => {
        if (tag === 'TOO_GENERIC') return t('feedbackReasonTooGeneric')
        if (tag === 'WRONG_LANGUAGE') return t('feedbackReasonWrongLanguage')
        if (tag === 'MISSED_TASK') return t('feedbackReasonMissedTask')
        if (tag === 'FORMATTING') return t('feedbackReasonFormatting')
        return t('feedbackReasonOther')
      })
      return { row, createdAtLabel, verdictLabel, reasonLabels }
    })
  }, [rows, t])

  return (
    <div>
      <h1 className="page-title">{t('feedbackPageTitle')}</h1>
      <p className="page-description">{t('feedbackPageDescription')}</p>

      <div className="card">
        {loading ? (
          <div className="empty-state">{t('feedbackPageLoading')}</div>
        ) : error ? (
          <div className="error-text">{error}</div>
        ) : renderedRows.length === 0 ? (
          <div className="empty-state">{t('feedbackPageEmpty')}</div>
        ) : (
          <>
            <div className="table-wrapper">
              <table className="table">
                <thead>
                  <tr>
                    <th>{t('feedbackPageColCreatedAt')}</th>
                    <th>{t('feedbackPageColVerdict')}</th>
                    <th>{t('feedbackPageColReasons')}</th>
                    <th>{t('feedbackPageColComment')}</th>
                    <th>{t('feedbackPageColPromptVersion')}</th>
                    <th>{t('feedbackPageColLanguage')}</th>
                    <th>{t('feedbackPageColModel')}</th>
                    <th>{t('feedbackPageColStudent')}</th>
                    <th>{t('feedbackPageColCorrelation')}</th>
                  </tr>
                </thead>
                <tbody>
                  {renderedRows.map(({ row, createdAtLabel, verdictLabel, reasonLabels }) => (
                    <tr
                      key={row.feedbackId}
                      onClick={() => navigate(`/prompt-feedback/${row.feedbackId}`)}
                      style={{ cursor: 'pointer' }}
                      aria-label={t('feedbackPageOpenDetails')}
                    >
                      <td>{createdAtLabel}</td>
                      <td>
                        <span className="tag">{verdictLabel}</span>
                      </td>
                      <td>
                        {reasonLabels.length === 0 ? (
                          <span className="info-text">{t('feedbackPageNoReasons')}</span>
                        ) : (
                          <div className="chips">
                            {reasonLabels.map((reason, idx) => (
                              <span key={`${row.feedbackId}-reason-${idx}`}>{reason}</span>
                            ))}
                          </div>
                        )}
                      </td>
                      <td>{row.comment?.trim() || t('feedbackPageNoComment')}</td>
                      <td>{row.promptVersion || '-'}</td>
                      <td>{row.preferredLanguage || '-'}</td>
                      <td>{formatModelLabel(row.modelUsed, row.modelRole, t)}</td>
                      <td>{row.studentProfileId == null ? t('customNoSpecificStudent') : row.studentProfileId}</td>
                      <td>{row.correlationId || '-'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="form-actions" style={{ marginTop: '0.75rem', justifyContent: 'space-between' }}>
              <span className="info-text">
                {t('feedbackPagePaginationSummary')
                  .replace('{start}', String(page * pageSize + 1))
                  .replace('{end}', String(Math.min((page + 1) * pageSize, totalItems)))
                  .replace('{total}', String(totalItems))}
              </span>
              <div style={{ display: 'flex', gap: '0.5rem' }}>
                <button
                  type="button"
                  className="secondary-button"
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  disabled={page === 0}
                >
                  {t('feedbackPagePrevious')}
                </button>
                <span className="info-text" style={{ alignSelf: 'center' }}>
                  {t('feedbackPagePageIndicator')
                    .replace('{page}', String(page + 1))
                    .replace('{totalPages}', String(Math.max(totalPages, 1)))}
                </span>
                <button
                  type="button"
                  className="secondary-button"
                  onClick={() => setPage((p) => p + 1)}
                  disabled={page + 1 >= totalPages}
                >
                  {t('feedbackPageNext')}
                </button>
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  )
}
