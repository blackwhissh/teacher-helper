import type { FormEvent } from 'react'
import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
  createStudentProfile,
  getStudentProfile,
  updateStudentProfile,
  type StudentProfileCreateUpdateRequest,
} from '../api'
import {
  GRADE_YEAR_OPTIONS,
  PRIMARY_CONDITION_OPTIONS,
  PROGRAM_OPTIONS,
  isGradeYearOption,
  isProgramOption,
  joinPrimaryConditions,
  parsePrimaryConditions,
} from '../constants'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

type Mode = 'create' | 'edit'

export function StudentProfileFormPage() {
  const { t } = useLanguage()
  const params = useParams()
  const navigate = useNavigate()
  const mode: Mode = params.id ? 'edit' : 'create'

  const [form, setForm] = useState<StudentProfileCreateUpdateRequest>({
    studentName: '',
    program: '',
    gradeYear: '',
    primaryCondition: '',
    strengths: '',
    interests: '',
    learningStyles: '',
    accommodations: '',
    notesForAi: '',
    preferredLanguage: 'EN',
  })
  const [loading, setLoading] = useState(mode === 'edit')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (mode === 'edit' && params.id) {
      const id = Number.parseInt(params.id, 10)
      const load = async () => {
        try {
          const existing = await getStudentProfile(id)
          setForm({
            studentName: existing.studentName,
            program: existing.program,
            gradeYear: existing.gradeYear,
            primaryCondition: existing.primaryCondition,
            strengths: existing.strengths ?? '',
            interests: existing.interests ?? '',
            learningStyles: existing.learningStyles ?? '',
            accommodations: existing.accommodations ?? '',
            notesForAi: existing.notesForAi ?? '',
            preferredLanguage: existing.preferredLanguage,
          })
        } catch (err) {
          console.error(err)
          setError(t('couldNotLoadProfile'))
        } finally {
          setLoading(false)
        }
      }
      void load()
    }
  }, [mode, params.id])

  const handleChange =
    (field: keyof StudentProfileCreateUpdateRequest) =>
    (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) => {
      setForm((prev) => ({ ...prev, [field]: e.target.value }))
    }

  const programOptions = [
    ...PROGRAM_OPTIONS,
    ...(form.program && !isProgramOption(form.program) ? [form.program] : []),
  ]
  const gradeYearOptions = [
    ...GRADE_YEAR_OPTIONS,
    ...(form.gradeYear && !isGradeYearOption(form.gradeYear) ? [form.gradeYear] : []),
  ]

  const primaryConditionSelected = parsePrimaryConditions(form.primaryCondition)
  const primaryConditionOptions = [
    ...PRIMARY_CONDITION_OPTIONS,
    ...primaryConditionSelected.filter((v) => !PRIMARY_CONDITION_OPTIONS.includes(v as typeof PRIMARY_CONDITION_OPTIONS[number])),
  ]
  const togglePrimaryCondition = (option: string) => {
    const next = primaryConditionSelected.includes(option)
      ? primaryConditionSelected.filter((s) => s !== option)
      : [...primaryConditionSelected, option]
    setForm((prev) => ({ ...prev, primaryCondition: joinPrimaryConditions(next) }))
  }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!form.program?.trim() || !form.gradeYear?.trim()) {
      setError(t('couldNotSaveProfile'))
      return
    }
    if (!form.primaryCondition?.trim()) {
      setError(t('selectAtLeastOneCondition'))
      return
    }
    setSaving(true)
    try {
      if (mode === 'create') {
        await createStudentProfile(form)
      } else if (mode === 'edit' && params.id) {
        const id = Number.parseInt(params.id, 10)
        await updateStudentProfile(id, form)
      }
      navigate('/students')
    } catch (err) {
      console.error(err)
      setError(t('couldNotSaveProfile'))
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <h1 className="page-title">
        {mode === 'create' ? t('createStudentProfileTitle') : t('editStudentProfileTitle')}
      </h1>
      <p className="page-description">{t('studentProfileDescription')}</p>

      <div className="card">
        {loading ? (
          <div className="empty-state">{t('loadingProfile')}</div>
        ) : (
          <form className="form-grid" onSubmit={handleSubmit}>
            <div className="form-field">
              <label className="form-label" htmlFor="studentName">
                {t('studentName')}
              </label>
              <input
                id="studentName"
                className="form-input"
                value={form.studentName}
                onChange={handleChange('studentName')}
                required
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="program">
                {t('programCurriculum')}
              </label>
              <select
                id="program"
                className="form-select"
                value={form.program}
                onChange={handleChange('program')}
                required
              >
                <option value="">{t('selectProgram')}</option>
                {programOptions.map((opt) => (
                  <option key={opt} value={opt}>
                    {opt}
                  </option>
                ))}
              </select>
              <p className="form-help-text">{t('programHelpText')}</p>
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="gradeYear">
                {t('gradeYearLabel')}
              </label>
              <select
                id="gradeYear"
                className="form-select"
                value={form.gradeYear}
                onChange={handleChange('gradeYear')}
                required
              >
                <option value="">{t('selectGradeYear')}</option>
                {gradeYearOptions.map((opt) => (
                  <option key={opt} value={opt}>
                    {opt}
                  </option>
                ))}
              </select>
              <p className="form-help-text">{t('gradeYearHelpText')}</p>
            </div>

            <div className="form-field">
              <div className="form-label">{t('primaryConditionDiagnosis')}</div>
              <p className="form-help-text" style={{ marginTop: 0, marginBottom: '0.5rem' }}>
                {t('conditionHelpText')}
              </p>
              <div
                style={{
                  border: '1px solid #e5e7eb',
                  borderRadius: '0.5rem',
                  padding: '0.75rem',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '0.35rem',
                }}
              >
                {primaryConditionOptions.map((option) => (
                  <label
                    key={option}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '0.5rem',
                      cursor: 'pointer',
                      fontSize: '0.9rem',
                    }}
                  >
                    <input
                      type="checkbox"
                      checked={primaryConditionSelected.includes(option)}
                      onChange={() => togglePrimaryCondition(option)}
                    />
                    <span>{option}</span>
                  </label>
                ))}
              </div>
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="strengths">
                {t('strengths')}
              </label>
              <textarea
                id="strengths"
                className="form-textarea"
                value={form.strengths}
                onChange={handleChange('strengths')}
                placeholder={t('strengthsPlaceholder')}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="interests">
                {t('interests')}
              </label>
              <textarea
                id="interests"
                className="form-textarea"
                value={form.interests}
                onChange={handleChange('interests')}
                placeholder={t('interestsPlaceholder')}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="learningStyles">
                {t('learningSensoryProfile')}
              </label>
              <textarea
                id="learningStyles"
                className="form-textarea"
                value={form.learningStyles}
                onChange={handleChange('learningStyles')}
                placeholder={t('learningSensoryPlaceholder')}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="accommodations">
                {t('accommodationsSupports')}
              </label>
              <textarea
                id="accommodations"
                className="form-textarea"
                value={form.accommodations}
                onChange={handleChange('accommodations')}
                placeholder={t('accommodationsPlaceholder')}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="notesForAi">
                {t('notesForAi')}
              </label>
              <textarea
                id="notesForAi"
                className="form-textarea"
                value={form.notesForAi}
                onChange={handleChange('notesForAi')}
                placeholder={t('notesForAiPlaceholder')}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="preferredLanguage">
                {t('preferredLanguageForMaterials')}
              </label>
              <select
                id="preferredLanguage"
                className="form-select"
                value={form.preferredLanguage}
                onChange={handleChange('preferredLanguage')}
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

            <div className="form-actions" style={{ gridColumn: '1 / -1' }}>
              <button
                type="button"
                className="secondary-button"
                onClick={() => navigate('/students')}
              >
                {t('cancel')}
              </button>
              <button type="submit" className="primary-button" disabled={saving}>
                {saving ? t('saving') : mode === 'create' ? t('createProfile') : t('saveChanges')}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  )
}

