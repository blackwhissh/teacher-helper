import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { getCustomPromptFeedbackDetail, type PromptFeedbackDetailResponse } from '../api'
import { useLanguage } from '../LanguageContext'

export function PromptFeedbackDetailPage() {
  const { feedbackId = '' } = useParams()
  const navigate = useNavigate()
  const { t } = useLanguage()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [detail, setDetail] = useState<PromptFeedbackDetailResponse | null>(null)

  useEffect(() => {
    const load = async () => {
      try {
        setLoading(true)
        setError(null)
        const data = await getCustomPromptFeedbackDetail(feedbackId)
        setDetail(data)
      } catch (err) {
        console.error(err)
        setError(t('feedbackPageDetailLoadFailed'))
      } finally {
        setLoading(false)
      }
    }
    if (feedbackId) {
      void load()
    }
  }, [feedbackId, t])

  const reasonLabels = useMemo(() => {
    if (!detail) return []
    return detail.reasonTags.map((tag) => {
      if (tag === 'TOO_GENERIC') return t('feedbackReasonTooGeneric')
      if (tag === 'WRONG_LANGUAGE') return t('feedbackReasonWrongLanguage')
      if (tag === 'MISSED_TASK') return t('feedbackReasonMissedTask')
      if (tag === 'FORMATTING') return t('feedbackReasonFormatting')
      return t('feedbackReasonOther')
    })
  }, [detail, t])

  const verificationReadable = useMemo(() => {
    if (!detail?.verificationSnapshotJson?.trim()) return null
    try {
      return JSON.parse(detail.verificationSnapshotJson) as Record<string, unknown>
    } catch {
      return detail.verificationSnapshotJson
    }
  }, [detail])

  const verificationEntries = useMemo(() => {
    if (!verificationReadable || typeof verificationReadable === 'string') {
      return []
    }
    return Object.entries(verificationReadable)
  }, [verificationReadable])

  const formatVerificationValue = (value: unknown, key?: string): string => {
    if (value == null) return '-'
    if (key === 'modelRole' && typeof value === 'string') {
      if (value === 'translation') return t('aiModelRoleTranslation')
      if (value === 'analysis') return t('aiModelRoleAnalysis')
    }
    if (typeof value === 'string') return value || '-'
    if (typeof value === 'number' || typeof value === 'boolean') return String(value)
    if (Array.isArray(value)) {
      if (value.length === 0) return '-'
      return value
        .map((item) => {
          if (item == null) return '-'
          if (typeof item === 'string' || typeof item === 'number' || typeof item === 'boolean') {
            return String(item)
          }
          return JSON.stringify(item)
        })
        .join('\n')
    }
    return JSON.stringify(value, null, 2)
  }

  const formatModelLabel = (modelUsed?: string | null, modelRole?: string | null): string => {
    if (!modelUsed?.trim()) {
      return '-'
    }
    if (!modelRole?.trim()) {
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

  const prettifyKey = (key: string): string => {
    if (key === 'modelUsed') return t('feedbackPageDetailModel')
    if (key === 'modelRole') return t('feedbackPageDetailModelRole')
    const withSpaces = key
      .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
      .replace(/_/g, ' ')
      .trim()
    return withSpaces.charAt(0).toUpperCase() + withSpaces.slice(1)
  }

  return (
    <div>
      <div className="form-actions" style={{ marginTop: 0, marginBottom: '0.75rem', justifyContent: 'flex-start' }}>
        <button type="button" className="secondary-button" onClick={() => navigate('/prompt-feedback')}>
          {t('feedbackPageBackToList')}
        </button>
      </div>
      <h1 className="page-title">{t('feedbackPageDetailTitle')}</h1>
      <p className="page-description">{t('feedbackPageDetailDescription')}</p>

      <div className="card">
        {loading ? (
          <div className="empty-state">{t('feedbackPageDetailLoading')}</div>
        ) : error ? (
          <div className="error-text">{error}</div>
        ) : !detail ? (
          <div className="empty-state">{t('feedbackPageDetailEmpty')}</div>
        ) : (
          <div className="form-grid">
            <div className="form-field">
              <span className="form-label">{t('feedbackPageColVerdict')}</span>
              <span>{detail.verdict === 'GOOD' ? t('feedbackGood') : t('feedbackNeedsImprovement')}</span>
            </div>
            <div className="form-field">
              <span className="form-label">{t('feedbackPageColCreatedAt')}</span>
              <span>
                {detail.createdAt ? new Date(detail.createdAt).toLocaleString() : t('feedbackPageUnknownTime')}
              </span>
            </div>
            <div className="form-field" style={{ gridColumn: '1 / -1' }}>
              <span className="form-label">{t('feedbackPageColReasons')}</span>
              {reasonLabels.length === 0 ? (
                <span>{t('feedbackPageNoReasons')}</span>
              ) : (
                <div className="chips">
                  {reasonLabels.map((reason, idx) => (
                    <span key={`detail-reason-${idx}`}>{reason}</span>
                  ))}
                </div>
              )}
            </div>
            <div className="form-field" style={{ gridColumn: '1 / -1' }}>
              <span className="form-label">{t('feedbackPageColComment')}</span>
              <span>{detail.comment?.trim() || t('feedbackPageNoComment')}</span>
            </div>
            <div className="form-field">
              <span className="form-label">{t('feedbackPageColPromptVersion')}</span>
              <span>{detail.promptVersion || '-'}</span>
            </div>
            <div className="form-field">
              <span className="form-label">{t('feedbackPageColLanguage')}</span>
              <span>{detail.preferredLanguage || '-'}</span>
            </div>
            <div className="form-field">
              <span className="form-label">{t('feedbackPageColStudent')}</span>
              <span>{detail.studentProfileId == null ? t('customNoSpecificStudent') : detail.studentProfileId}</span>
            </div>
            <div className="form-field">
              <span className="form-label">{t('feedbackPageColCorrelation')}</span>
              <span>{detail.correlationId || '-'}</span>
            </div>
            <div className="form-field">
              <span className="form-label">{t('feedbackPageDetailModel')}</span>
              <span>{formatModelLabel(detail.modelUsed, detail.modelRole)}</span>
            </div>
            <div className="form-field" style={{ gridColumn: '1 / -1' }}>
              <span className="form-label">{t('feedbackPageDetailTaskPrompt')}</span>
              {detail.taskPrompt?.trim() ? (
                <pre
                  style={{
                    margin: 0,
                    whiteSpace: 'pre-wrap',
                    overflowX: 'auto',
                    background: '#f9fafb',
                    border: '1px solid #e5e7eb',
                    borderRadius: '0.5rem',
                    padding: '0.75rem',
                  }}
                >
                  {detail.taskPrompt}
                </pre>
              ) : (
                <div className="info-text">{t('feedbackPageDetailLegacyMissingContent')}</div>
              )}
            </div>
            <div className="form-field" style={{ gridColumn: '1 / -1' }}>
              <span className="form-label">{t('feedbackPageDetailGeneratedContent')}</span>
              {detail.generatedContent?.trim() ? (
                <pre
                  style={{
                    margin: 0,
                    whiteSpace: 'pre-wrap',
                    overflowX: 'auto',
                    background: '#f9fafb',
                    border: '1px solid #e5e7eb',
                    borderRadius: '0.5rem',
                    padding: '0.75rem',
                  }}
                >
                  {detail.generatedContent}
                </pre>
              ) : (
                <div className="info-text">{t('feedbackPageDetailLegacyMissingContent')}</div>
              )}
            </div>
            <div className="form-field" style={{ gridColumn: '1 / -1' }}>
              <span className="form-label">{t('feedbackPageDetailVerification')}</span>
              {!verificationReadable ? (
                <span>-</span>
              ) : typeof verificationReadable === 'string' ? (
                <pre
                  style={{
                    margin: 0,
                    whiteSpace: 'pre-wrap',
                    overflowX: 'auto',
                    background: '#f9fafb',
                    border: '1px solid #e5e7eb',
                    borderRadius: '0.5rem',
                    padding: '0.75rem',
                  }}
                >
                  {verificationReadable}
                </pre>
              ) : (
                <div
                  style={{
                    display: 'grid',
                    gap: '0.6rem',
                    padding: '0.75rem',
                    background: '#f9fafb',
                    border: '1px solid #e5e7eb',
                    borderRadius: '0.5rem',
                  }}
                >
                  {verificationEntries.map(([key, value]) => (
                    <div key={key}>
                      <div style={{ fontSize: '0.8rem', color: '#4b5563', fontWeight: 600 }}>
                        {prettifyKey(key)}
                      </div>
                      <pre
                        style={{
                          margin: '0.2rem 0 0',
                          whiteSpace: 'pre-wrap',
                          overflowX: 'auto',
                          fontFamily: 'inherit',
                        }}
                      >
                        {formatVerificationValue(value, key)}
                      </pre>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
