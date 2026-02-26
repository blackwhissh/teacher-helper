import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
  adaptInternalUnit,
  deleteAdaptation,
  downloadAdaptationPdf,
  getAdaptationsForUnit,
  listStudentProfiles,
  getUnitPlan,
  type AdaptedUnitPlanResponse,
  type StudentProfile,
  type UnitPlan,
} from '../api'
import { gradeYearMatches } from '../constants'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

const ADAPTATION_LABELS: Record<string, Record<string, string>> = {
  EN: {
    adaptationSummary: 'Adaptation summary',
    adaptedOverview: 'Adapted overview',
    adaptedActivities: 'Adapted activities',
    original: 'Original',
    adapted: 'Adapted',
    supports: 'Supports',
    adaptedAssessments: 'Adapted assessments',
    formatChanges: 'Format changes',
    generalRecommendations: 'General recommendations',
    noActivities: 'No adapted activities returned.',
    noSupportItems: 'No support items.',
    noAssessments: 'No adapted assessments returned.',
    noFormatChanges: 'No format changes provided.',
    noRecommendations: 'No recommendations returned.',
    downloadPdf: 'Download PDF',
    deleteAdaptation: 'Delete this adaptation',
  },
  KA: {
    adaptationSummary: 'ადაპტაციის შეჯამება',
    adaptedOverview: 'ადაპტირებული მიმოხილვა',
    adaptedActivities: 'ადაპტირებული აქტივობები',
    original: 'ორიგინალი',
    adapted: 'ადაპტირებული',
    supports: 'მხარდაჭერა',
    adaptedAssessments: 'ადაპტირებული შეფასებები',
    formatChanges: 'ფორმატის ცვლილებები',
    generalRecommendations: 'ზოგადი რეკომენდაციები',
    noActivities: 'ადაპტირებული აქტივობები არ არის.',
    noSupportItems: 'მხარდაჭერის ელემენტები არ არის.',
    noAssessments: 'ადაპტირებული შეფასებები არ არის.',
    noFormatChanges: 'ფორმატის ცვლილებები არ მოწოდებულა.',
    noRecommendations: 'რეკომენდაციები არ არის.',
    downloadPdf: 'PDF-ის ჩამოტვირთვა',
    deleteAdaptation: 'ამ ადაპტაციის წაშლა',
  },
}

function getAdaptationLabels(lang: string): Record<string, string> {
  return ADAPTATION_LABELS[lang === 'KA' ? 'KA' : 'EN'] ?? ADAPTATION_LABELS.EN
}

export function AdaptUnitPage() {
  const { t } = useLanguage()
  const params = useParams()
  const navigate = useNavigate()
  const unitId = params.id ? Number.parseInt(params.id, 10) : NaN

  const [unit, setUnit] = useState<UnitPlan | null>(null)
  const [profiles, setProfiles] = useState<StudentProfile[]>([])
  const [selectedProfileIds, setSelectedProfileIds] = useState<number[]>([])
  const [preferredLanguage, setPreferredLanguage] = useState('EN')
  const [loading, setLoading] = useState(true)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [adaptations, setAdaptations] = useState<AdaptedUnitPlanResponse[]>([])
  const [activeAdaptationId, setActiveAdaptationId] = useState<number | null>(null)

  useEffect(() => {
    if (!Number.isFinite(unitId)) {
        setError(t('invalidUnitId'))
      setLoading(false)
      return
    }

    const load = async () => {
      try {
        const [unitData, profileData, adaptationData] = await Promise.all([
          getUnitPlan(unitId),
          listStudentProfiles(),
          getAdaptationsForUnit(unitId),
        ])
        setUnit(unitData)
        const unitProgram = (unitData.program ?? '').trim()
        const matchingProfiles = profileData.filter(
          (p) =>
            (p.program ?? '').trim() === unitProgram &&
            gradeYearMatches(p.gradeYear ?? '', unitData.gradeYear ?? ''),
        )
        setProfiles(matchingProfiles)
        setSelectedProfileIds((prev) =>
          prev.filter((id) => matchingProfiles.some((p) => p.id === id)),
        )
        setAdaptations(adaptationData)
        setActiveAdaptationId(adaptationData[0]?.id ?? null)
      } catch (err) {
        console.error(err)
        setError(t('couldNotLoadUnitAndStudents'))
      } finally {
        setLoading(false)
      }
    }
    void load()
  }, [unitId])

  const toggleProfile = (id: number) => {
    setSelectedProfileIds((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id],
    )
  }

  const languageLabel = preferredLanguage === 'KA' ? 'Georgian' : 'English'
  const existingOverwrites = adaptations.filter(
    (a) =>
      selectedProfileIds.includes(a.studentProfileId) &&
      a.preferredLanguage === preferredLanguage,
  )
  const overwriteWarning =
    existingOverwrites.length > 0
      ? `An adaptation already exists for ${existingOverwrites.map((a) => a.studentName ?? `Student ${a.studentProfileId}`).join(', ')} with language ${languageLabel}. Generating again will overwrite ${existingOverwrites.length === 1 ? 'it' : 'them'}.`
      : null

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!unit) return
    if (selectedProfileIds.length === 0) {
      setError(t('selectAtLeastOne'))
      return
    }
    if (overwriteWarning && !window.confirm(`${overwriteWarning}\n\nDo you want to continue?`)) {
      return
    }
    setError(null)
    setSubmitting(true)
    try {
      const result = await adaptInternalUnit({
        unitPlanId: unit.id,
        studentProfileIds: selectedProfileIds,
        preferredLanguage,
      })
      setAdaptations((prev) => {
        const next = [...prev]
        for (const a of result.adaptations) {
          const idx = next.findIndex(
            (x) =>
              x.studentProfileId === a.studentProfileId &&
              x.preferredLanguage === a.preferredLanguage,
          )
          if (idx >= 0) next[idx] = a
          else next.push(a)
        }
        return next
      })
      setActiveAdaptationId(result.adaptations[0]?.id ?? null)
    } catch (err) {
      console.error(err)
      setError(t('couldNotGenerate'))
    } finally {
      setSubmitting(false)
    }
  }

  const activeAdaptation =
    adaptations.find((a) => a.id === activeAdaptationId) ?? adaptations[0] ?? null
  const labels = getAdaptationLabels(activeAdaptation?.preferredLanguage ?? 'EN')

  const handleDeleteAdaptation = async () => {
    if (!activeAdaptation?.id) {
      return
    }
    try {
      await deleteAdaptation(activeAdaptation.id)
      setAdaptations((prev) => prev.filter((a) => a.id !== activeAdaptation.id))
      setActiveAdaptationId(() => {
        const remaining = adaptations.filter((a) => a.id !== activeAdaptation.id)
        return remaining[0]?.id ?? null
      })
    } catch (err) {
      console.error(err)
      setError('Could not delete this adaptation.')
    }
  }

  const handleDownloadPdf = async () => {
    if (!activeAdaptation?.id) {
      return
    }
    try {
      const blob = await downloadAdaptationPdf(activeAdaptation.id)
      const url = window.URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `adaptation-${activeAdaptation.unitPlanId}-${activeAdaptation.studentProfileId}.pdf`
      document.body.appendChild(link)
      link.click()
      link.remove()
      window.URL.revokeObjectURL(url)
    } catch (err) {
      console.error(err)
      setError('Could not download adaptation PDF.')
    }
  }

  return (
    <div>
      <h1 className="page-title">{t('adaptUnitTitle')}</h1>
      <p className="page-description">{t('adaptUnitDescription')}</p>

      <div className="card">
        {loading ? (
          <div className="empty-state">{t('loadingUnitAndStudents')}</div>
        ) : (
          <>
            {unit && (
              <div className="card-header" style={{ marginBottom: '1rem' }}>
                <div>
                  <div className="card-title">{unit.title}</div>
                  <div className="card-subtitle">
                    {unit.program} · {unit.subject} · {unit.gradeYear}
                  </div>
                </div>
              </div>
            )}

            <form className="form-grid" onSubmit={handleSubmit}>
              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <label className="form-label">{t('specialStudentsToAdapt')}</label>
                {profiles.length === 0 ? (
                  <p className="empty-state">
                    {unit ? t('noMatchingStudents') : t('noProfilesCreateFirst')}
                  </p>
                ) : (
                  <div
                    style={{
                      border: '1px solid #e5e7eb',
                      borderRadius: '0.75rem',
                      padding: '0.75rem',
                      maxHeight: '220px',
                      overflow: 'auto',
                    }}
                  >
                    {profiles.map((p) => (
                      <label
                        key={p.id}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          gap: '0.5rem',
                          padding: '0.35rem 0.25rem',
                          cursor: 'pointer',
                        }}
                      >
                        <input
                          type="checkbox"
                          checked={selectedProfileIds.includes(p.id)}
                          onChange={() => toggleProfile(p.id)}
                        />
                        <span>
                          <span style={{ fontWeight: 500 }}>{p.studentName}</span>{' '}
                          <span style={{ color: '#6b7280', fontSize: '0.85rem' }}>
                            ({p.program}, {p.gradeYear}, {p.primaryCondition})
                          </span>
                        </span>
                      </label>
                    ))}
                  </div>
                )}
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="preferredLanguage">
                  {t('preferredLanguageForAdaptation')}
                </label>
                <select
                  id="preferredLanguage"
                  className="form-select"
                  value={preferredLanguage}
                  onChange={(e) => setPreferredLanguage(e.target.value)}
                >
                  <option value="EN">{t('languageEnglish')}</option>
                  <option value="KA">{t('languageGeorgian')}</option>
                </select>
              </div>

              {error && (
                <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                  <p className="error-text">{error}</p>
                </div>
              )}

              {overwriteWarning && (
                <div
                  className="form-field"
                  style={{
                    gridColumn: '1 / -1',
                    padding: '0.75rem 1rem',
                    background: '#fef3c7',
                    border: '1px solid #f59e0b',
                    borderRadius: '0.5rem',
                  }}
                >
                  <p style={{ margin: 0, color: '#92400e', fontSize: '0.9rem' }}>
                    {overwriteWarning}
                  </p>
                </div>
              )}

              <div className="form-actions" style={{ gridColumn: '1 / -1' }}>
                <button
                  type="button"
                  className="secondary-button"
                  onClick={() => navigate(`/unit-plans/${unitId}/edit`)}
                >
                  {t('backToUnit')}
                </button>
                <button
                  type="submit"
                  className="primary-button"
                  disabled={submitting || profiles.length === 0}
                >
                  {submitting ? t('generatingWithGemini') : t('generateAdaptations')}
                </button>
              </div>
            </form>
            {submitting && (
              <div className="form-field" style={{ gridColumn: '1 / -1', marginTop: '1.25rem' }}>
                <p className="info-text">{t('generatingHint')}</p>
              </div>
            )}

            {adaptations.length > 0 && (
              <div className="form-field" style={{ gridColumn: '1 / -1', marginTop: '1.5rem' }}>
                <label className="form-label">{t('adaptedResults')}</label>

                <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginBottom: '1rem' }}>
                  {adaptations.map((a) => {
                    const isActive =
                      (activeAdaptationId != null && a.id === activeAdaptationId) ||
                      (activeAdaptationId == null && adaptations[0]?.id === a.id)
                    return (
                      <button
                        key={`${a.id ?? 'temp'}-${a.studentProfileId}-${a.preferredLanguage}`}
                        type="button"
                        className={isActive ? 'primary-button' : 'secondary-button'}
                        onClick={() => setActiveAdaptationId(a.id ?? null)}
                        style={{ padding: '0.4rem 0.75rem' }}
                      >
                        {a.studentName ?? `Student ${a.studentProfileId}`} ({a.preferredLanguage})
                      </button>
                    )
                  })}
                </div>

                {activeAdaptation && (
                  <div
                    style={{
                      border: '1px solid #e5e7eb',
                      borderRadius: '0.75rem',
                      padding: '1rem',
                      background: '#fff',
                    }}
                  >
                    {activeAdaptation.errorMessage ? (
                      <p className="error-text">{activeAdaptation.errorMessage}</p>
                    ) : (
                      <>
                        <div style={{ marginBottom: '1rem' }}>
                          <div className="form-label">{labels.adaptationSummary}</div>
                          <p className="info-text">{activeAdaptation.adaptationSummary || '-'}</p>
                        </div>

                        <div style={{ marginBottom: '1rem' }}>
                          <div className="form-label">{labels.adaptedOverview}</div>
                          <p className="info-text">{activeAdaptation.adaptedOverview || '-'}</p>
                        </div>

                        <div style={{ marginBottom: '1rem' }}>
                          <div className="form-label">{labels.adaptedActivities}</div>
                          {activeAdaptation.adaptedActivities.length === 0 ? (
                            <p className="empty-state">{labels.noActivities}</p>
                          ) : (
                            activeAdaptation.adaptedActivities.map((activity, idx) => (
                              <div
                                key={`${activity.originalActivitySummary}-${idx}`}
                                style={{
                                  border: '1px solid #e5e7eb',
                                  borderRadius: '0.5rem',
                                  padding: '0.75rem',
                                  marginBottom: '0.5rem',
                                }}
                              >
                                <p style={{ margin: 0, fontWeight: 600 }}>{labels.original}</p>
                                <p className="info-text">{activity.originalActivitySummary || '-'}</p>
                                <p style={{ margin: 0, fontWeight: 600 }}>{labels.adapted}</p>
                                <p className="info-text">{activity.adaptedDescription || '-'}</p>
                                <p style={{ margin: 0, fontWeight: 600 }}>{labels.supports}</p>
                                {activity.supports?.length ? (
                                  <ul style={{ margin: '0.25rem 0 0 1rem' }}>
                                    {activity.supports.map((s) => (
                                      <li key={s} className="info-text">
                                        {s}
                                      </li>
                                    ))}
                                  </ul>
                                ) : (
                                  <p className="empty-state">{labels.noSupportItems}</p>
                                )}
                              </div>
                            ))
                          )}
                        </div>

                        <div style={{ marginBottom: '1rem' }}>
                          <div className="form-label">{labels.adaptedAssessments}</div>
                          {activeAdaptation.adaptedAssessments.length === 0 ? (
                            <p className="empty-state">{labels.noAssessments}</p>
                          ) : (
                            activeAdaptation.adaptedAssessments.map((assessment, idx) => (
                              <div
                                key={`${assessment.originalAssessmentSummary}-${idx}`}
                                style={{
                                  border: '1px solid #e5e7eb',
                                  borderRadius: '0.5rem',
                                  padding: '0.75rem',
                                  marginBottom: '0.5rem',
                                }}
                              >
                                <p style={{ margin: 0, fontWeight: 600 }}>{labels.original}</p>
                                <p className="info-text">{assessment.originalAssessmentSummary || '-'}</p>
                                <p style={{ margin: 0, fontWeight: 600 }}>{labels.adapted}</p>
                                <p className="info-text">{assessment.adaptedTaskDescription || '-'}</p>
                                <p style={{ margin: 0, fontWeight: 600 }}>{labels.formatChanges}</p>
                                {assessment.formatChanges?.length ? (
                                  <ul style={{ margin: '0.25rem 0 0 1rem' }}>
                                    {assessment.formatChanges.map((f) => (
                                      <li key={f} className="info-text">
                                        {f}
                                      </li>
                                    ))}
                                  </ul>
                                ) : (
                                  <p className="empty-state">{labels.noFormatChanges}</p>
                                )}
                              </div>
                            ))
                          )}
                        </div>

                        <div>
                          <div className="form-label">{labels.generalRecommendations}</div>
                          {activeAdaptation.generalRecommendations.length === 0 ? (
                            <p className="empty-state">{labels.noRecommendations}</p>
                          ) : (
                            <ul style={{ margin: '0.25rem 0 0 1rem' }}>
                              {activeAdaptation.generalRecommendations.map((r) => (
                                <li key={r} className="info-text">
                                  {r}
                                </li>
                              ))}
                            </ul>
                          )}
                        </div>
                      </>
                    )}

                    {activeAdaptation.id && (
                      <div className="form-actions" style={{ marginTop: '1rem' }}>
                        <button
                          type="button"
                          className="primary-button"
                          onClick={handleDownloadPdf}
                        >
                          {t('downloadPdf')}
                        </button>
                        <button
                          type="button"
                          className="secondary-button"
                          onClick={handleDeleteAdaptation}
                        >
                          {t('deleteAdaptation')}
                        </button>
                      </div>
                    )}
                  </div>
                )}
              </div>
            )}
          </>
        )}
      </div>
    </div>
  )
}

