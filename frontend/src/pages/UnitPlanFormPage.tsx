import type { FormEvent } from 'react'
import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import {
  createUnitPlan,
  deleteUnitPlan,
  getUnitPlan,
  updateUnitPlan,
  type Section,
  type Heading,
  type UnitPlanStructuredContent,
} from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

type Mode = 'create' | 'edit'

function SectionCard({
  section,
  onUpdate,
}: {
  section: Section
  onUpdate: (updated: Section) => void
}) {
  const { t } = useLanguage()
  const [collapsed, setCollapsed] = useState(false)
  const [editingContent, setEditingContent] = useState<string | null>(null)
  const [editingHeadingName, setEditingHeadingName] = useState<string | null>(null)
  const [editingSubheadingKey, setEditingSubheadingKey] = useState<string | null>(null)

  const handleContentChange = (value: string) => {
    onUpdate({ ...section, content: value || null })
  }

  const handleHeadingContentChange = (headingName: string, value: string) => {
    const headings = (section.headings ?? []).map((h) =>
      h.name === headingName ? { ...h, content: value || null } : h
    )
    onUpdate({ ...section, headings })
  }

  const handleSubheadingContentChange = (
    headingName: string,
    subheadingName: string,
    value: string
  ) => {
    const headings = (section.headings ?? []).map((h) => {
      if (h.name !== headingName || !h.subheadings) return h
      const subheadings = h.subheadings.map((s) =>
        s.name === subheadingName ? { ...s, content: value || null } : s
      )
      return { ...h, subheadings }
    })
    onUpdate({ ...section, headings })
  }

  const hasContent = section.content || (section.headings && section.headings.length > 0)

  return (
    <div className="section-card">
      <button
        type="button"
        className="section-card-header"
        onClick={() => setCollapsed(!collapsed)}
      >
        <span className="section-card-title">{section.name}</span>
        <span className="section-card-toggle">{collapsed ? '+' : '−'}</span>
      </button>
      {!collapsed && (
        <div className="section-card-body">
          {section.content != null && (
            <div className="content-block">
              {editingContent !== null ? (
                <>
                  <textarea
                    className="form-textarea editable-content"
                    value={editingContent}
                    onChange={(e) => setEditingContent(e.target.value)}
                    onBlur={() => {
                      handleContentChange(editingContent)
                      setEditingContent(null)
                    }}
                    autoFocus
                  />
                </>
              ) : (
                <div
                  className="content-display editable-content"
                  onClick={() => setEditingContent(section.content ?? '')}
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault()
                      setEditingContent(section.content ?? '')
                    }
                  }}
                >
                  {section.content || <span className="placeholder">{t('clickToAddContent')}</span>}
                </div>
              )}
            </div>
          )}
          {section.headings?.map((h) => (
            <HeadingBlock
              key={h.name}
              heading={h}
              onHeadingContentChange={(v) => handleHeadingContentChange(h.name, v)}
              onSubheadingContentChange={(shName, v) =>
                handleSubheadingContentChange(h.name, shName, v)
              }
              editingHeadingName={editingHeadingName}
              setEditingHeadingName={setEditingHeadingName}
              editingSubheadingKey={editingSubheadingKey}
              setEditingSubheadingKey={setEditingSubheadingKey}
            />
          ))}
          {!hasContent && (
            <div
              className="content-display placeholder"
              onClick={() => setEditingContent('')}
              role="button"
              tabIndex={0}
            >
              {t('clickToAddContent')}
            </div>
          )}
        </div>
      )}
    </div>
  )
}

function HeadingBlock({
  heading,
  onHeadingContentChange,
  onSubheadingContentChange,
  editingHeadingName,
  setEditingHeadingName,
  editingSubheadingKey,
  setEditingSubheadingKey,
}: {
  heading: Heading
  onHeadingContentChange: (value: string) => void
  onSubheadingContentChange: (subheadingName: string, value: string) => void
  editingHeadingName: string | null
  setEditingHeadingName: (v: string | null) => void
  editingSubheadingKey: string | null
  setEditingSubheadingKey: (v: string | null) => void
}) {
  const { t } = useLanguage()
  const subheadingKey = (shName: string) => `${heading.name}::${shName}`
  return (
    <div className="heading-block">
      <div className="heading-name">{heading.name}</div>
      {heading.content != null && (
        <div className="content-block">
          {editingHeadingName === heading.name ? (
            <textarea
              className="form-textarea editable-content"
              value={heading.content}
              onChange={(e) => onHeadingContentChange(e.target.value)}
              onBlur={() => setEditingHeadingName(null)}
              autoFocus
            />
          ) : (
            <div
              className="content-display editable-content"
              onClick={() => setEditingHeadingName(heading.name)}
              role="button"
              tabIndex={0}
            >
              {heading.content || <span className="placeholder">{t('clickToAdd')}</span>}
            </div>
          )}
        </div>
      )}
      {heading.subheadings?.map((sh) => (
        <div key={sh.name} className="subheading-block">
          <div className="subheading-name">{sh.name}</div>
          {editingSubheadingKey === subheadingKey(sh.name) ? (
            <textarea
              className="form-textarea editable-content"
              value={sh.content ?? ''}
              onChange={(e) => onSubheadingContentChange(sh.name, e.target.value)}
              onBlur={() => setEditingSubheadingKey(null)}
              autoFocus
            />
          ) : (
            <div
              className="content-display editable-content"
              onClick={() => setEditingSubheadingKey(subheadingKey(sh.name))}
              role="button"
              tabIndex={0}
            >
              {sh.content || <span className="placeholder">{t('clickToAdd')}</span>}
            </div>
          )}
        </div>
      ))}
    </div>
  )
}

export function UnitPlanFormPage() {
  const { t } = useLanguage()
  const params = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const mode: Mode = params.id ? 'edit' : 'create'
  const isAssignmentContext = location.pathname.startsWith('/assignments')

  const [title, setTitle] = useState('')
  const [program, setProgram] = useState('')
  const [subject, setSubject] = useState('')
  const [gradeYear, setGradeYear] = useState('')
  const [duration, setDuration] = useState('')
  const [structuredContent, setStructuredContent] = useState<UnitPlanStructuredContent | null>(null)
  const [loading, setLoading] = useState(mode === 'edit')
  const [saving, setSaving] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (mode === 'edit' && params.id) {
      const id = Number.parseInt(params.id, 10)
      const load = async () => {
        try {
          const existing = await getUnitPlan(id)
          setTitle(existing.title)
          setProgram(existing.program)
          setSubject(existing.subject)
          setGradeYear(existing.gradeYear)
          setDuration(existing.duration ?? '')
          setStructuredContent(existing.structuredContent ?? null)
        } catch (err) {
          console.error(err)
          setError(t('couldNotLoadUnitPlan'))
        } finally {
          setLoading(false)
        }
      }
      void load()
    }
  }, [mode, params.id])

  const handleSectionUpdate = (sectionId: string, updated: Section) => {
    setStructuredContent((prev) => {
      if (!prev?.sections) return prev
      const sections = prev.sections.map((s) => (s.id === sectionId ? updated : s))
      return { ...prev, sections }
    })
  }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSaving(true)
    try {
      if (mode === 'create') {
        const created = await createUnitPlan({
          title,
          program,
          subject,
          gradeYear,
          duration: duration || undefined,
          structuredContent: structuredContent ?? undefined,
        })
        navigate(`/unit-plans/${created.id}/edit`)
      } else if (mode === 'edit' && params.id) {
        const id = Number.parseInt(params.id, 10)
        await updateUnitPlan(id, {
          title,
          program,
          subject,
          gradeYear,
          duration: duration || undefined,
          structuredContent: structuredContent ?? undefined,
        })
        navigate(isAssignmentContext ? '/assignments' : '/unit-plans')
      }
    } catch (err) {
      console.error(err)
      setError(t('couldNotSaveUnit'))
    } finally {
      setSaving(false)
    }
  }

  const handleDelete = async () => {
    if (!params.id) return
    if (!window.confirm(t('deleteUnitConfirm').replace('{title}', title))) {
      return
    }
    setError(null)
    setDeleting(true)
    try {
      const id = Number.parseInt(params.id, 10)
      await deleteUnitPlan(id)
      navigate(isAssignmentContext ? '/assignments' : '/unit-plans')
    } catch (err) {
      console.error(err)
      setError(t('couldNotDeleteUnitPlan'))
    } finally {
      setDeleting(false)
    }
  }

  if (loading) {
    return (
      <div>
        <h1 className="page-title">
          {isAssignmentContext ? t('assignmentTitle') : t('unitPlanTitle')}
        </h1>
        <div className="card">
          <div className="empty-state">{t('loading')}</div>
        </div>
      </div>
    )
  }

  return (
    <div>
      <h1 className="page-title">
        {isAssignmentContext
          ? t('editAssignmentTitle')
          : mode === 'create'
            ? t('createUnitPlanTitle')
            : t('editUnitPlanTitle')}
      </h1>
      <p className="page-description">
        {isAssignmentContext
          ? t('editAssignmentDescription')
          : mode === 'create'
            ? t('createUnitPlanDescription')
            : t('editUnitPlanDescription')}
      </p>

      <form onSubmit={handleSubmit}>
        <div className="card" style={{ marginBottom: '1.5rem' }}>
          <div className="form-grid">
            <div className="form-field">
              <label className="form-label" htmlFor="title">
                {isAssignmentContext ? t('assignmentTitle') : t('unitTitle')}
              </label>
              <input
                id="title"
                className="form-input"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                required
              />
            </div>
            <div className="form-field">
              <label className="form-label" htmlFor="program">
                {t('program')}
              </label>
              <input
                id="program"
                className="form-input"
                value={program}
                onChange={(e) => setProgram(e.target.value)}
                required
              />
            </div>
            <div className="form-field">
              <label className="form-label" htmlFor="subject">
                {t('subject')}
              </label>
              <input
                id="subject"
                className="form-input"
                value={subject}
                onChange={(e) => setSubject(e.target.value)}
                required
              />
            </div>
            <div className="form-field">
              <label className="form-label" htmlFor="gradeYear">
                {t('gradeYearLabel')}
              </label>
              <input
                id="gradeYear"
                className="form-input"
                value={gradeYear}
                onChange={(e) => setGradeYear(e.target.value)}
                required
              />
            </div>
            <div className="form-field">
              <label className="form-label" htmlFor="duration">
                {t('duration')}
              </label>
              <input
                id="duration"
                className="form-input"
                value={duration}
                onChange={(e) => setDuration(e.target.value)}
                placeholder={t('durationPlaceholder')}
              />
            </div>
          </div>
        </div>

        {mode === 'edit' && structuredContent?.sections && structuredContent.sections.length > 0 && (
          <div className="sections-container">
            {structuredContent.sections
              .filter((s) => s.id !== 'summary')
              .filter((s, idx, arr) => {
                // Keep only the last occurrence of each section id (removes empty duplicate ATL Skills etc.)
                const lastIdx = arr.map((x) => x.id).lastIndexOf(s.id)
                return idx === lastIdx
              })
              .map((section) => (
              <SectionCard
                key={section.id}
                section={section}
                onUpdate={(updated) => handleSectionUpdate(section.id, updated)}
              />
            ))}
          </div>
        )}

        {error && <p className="error-text">{error}</p>}

        <div className="form-actions" style={{ marginTop: '1.5rem' }}>
          <button
            type="button"
            className="secondary-button"
            onClick={() => navigate(isAssignmentContext ? '/assignments' : '/unit-plans')}
          >
            {t('cancel')}
          </button>
          <button type="submit" className="primary-button" disabled={saving}>
            {saving ? t('saving') : mode === 'create' ? t('create') : t('saveChanges')}
          </button>
          {mode === 'edit' && params.id && (
            <>
              <button
                type="button"
                className="secondary-button"
                onClick={() =>
                  navigate(
                    isAssignmentContext
                      ? `/assignments/${params.id}/adapt`
                      : `/unit-plans/${params.id}/adapt`,
                  )
                }
              >
                {t('adaptForSpecialStudents')}
              </button>
              <button
                type="button"
                className="secondary-button"
                disabled={deleting}
                onClick={handleDelete}
                style={{ color: '#b91c1c', borderColor: '#fecaca' }}
              >
                {deleting
                  ? t('deleting')
                  : isAssignmentContext
                    ? t('deleteAssignmentButton')
                    : t('deleteUnitPlan')}
              </button>
            </>
          )}
        </div>
      </form>
    </div>
  )
}
