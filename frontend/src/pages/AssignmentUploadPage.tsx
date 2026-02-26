import { useCallback, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { uploadAssignmentPdf, createAssignmentFromText } from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

type InputMode = 'pdf' | 'text'

export function AssignmentUploadPage() {
  const { t } = useLanguage()
  const navigate = useNavigate()
  const [mode, setMode] = useState<InputMode>('pdf')
  const [file, setFile] = useState<File | null>(null)
  const [dragging, setDragging] = useState(false)
  const [pastedTitle, setPastedTitle] = useState('')
  const [pastedContent, setPastedContent] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const handleDrop = useCallback((e: React.DragEvent) => {
    e.preventDefault()
    setDragging(false)
    const f = e.dataTransfer.files[0]
    if (f?.type === 'application/pdf') {
      setFile(f)
      setError(null)
    } else {
      setError(t('pleaseSelectPdf'))
    }
  }, [t])

  const handleDragOver = useCallback((e: React.DragEvent) => {
    e.preventDefault()
    setDragging(true)
  }, [])

  const handleDragLeave = useCallback((e: React.DragEvent) => {
    e.preventDefault()
    setDragging(false)
  }, [])

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0]
    if (f?.type === 'application/pdf') {
      setFile(f)
      setError(null)
    } else if (f) {
      setError(t('pleaseSelectPdf'))
    }
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    setLoading(true)
    try {
      if (mode === 'pdf') {
        if (!file) {
          setError(t('pleaseSelectPdf'))
          setLoading(false)
          return
        }
        const result = await uploadAssignmentPdf(file)
        navigate(`/assignments/${result.id}/adapt`)
      } else {
        const content = pastedContent.trim()
        if (!content) {
          setError(t('assignmentContentRequired'))
          setLoading(false)
          return
        }
        const result = await createAssignmentFromText({
          title: pastedTitle.trim() || undefined,
          content,
        })
        navigate(`/assignments/${result.id}/adapt`)
      }
    } catch (err: unknown) {
      console.error(err)
      const msg =
        err && typeof err === 'object' && 'response' in err
          ? (err as { response?: { data?: { message?: string } } }).response?.data?.message
          : null
      setError(msg || t('uploadFailed'))
    } finally {
      setLoading(false)
    }
  }

  const canSubmit =
    mode === 'pdf' ? !!file : pastedContent.trim().length > 0

  return (
    <div>
      <h1 className="page-title">{t('uploadAssignmentPdf')}</h1>
      <p className="page-description">{t('assignmentUploadDescription')}</p>

      <div className="card">
        <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '1rem' }}>
          <button
            type="button"
            className={mode === 'pdf' ? 'primary-button' : 'secondary-button'}
            onClick={() => setMode('pdf')}
          >
            {t('uploadPdf')}
          </button>
          <button
            type="button"
            className={mode === 'text' ? 'primary-button' : 'secondary-button'}
            onClick={() => setMode('text')}
          >
            {t('pasteText')}
          </button>
        </div>

        <form onSubmit={handleSubmit}>
          {mode === 'pdf' && (
            <div
              className={`section-card ${dragging ? 'section-card-dragging' : ''}`}
              onDrop={handleDrop}
              onDragOver={handleDragOver}
              onDragLeave={handleDragLeave}
              style={{
                border: '2px dashed #d1d5db',
                borderRadius: '0.75rem',
                padding: '2rem',
                textAlign: 'center',
                cursor: 'pointer',
                marginBottom: '1rem',
              }}
            >
              <input
                type="file"
                accept=".pdf,application/pdf"
                onChange={handleFileChange}
                style={{ display: 'none' }}
                id="assignment-pdf-upload"
              />
              <label htmlFor="assignment-pdf-upload" style={{ cursor: 'pointer' }}>
                {file ? (
                  <span>{file.name}</span>
                ) : (
                  <span style={{ color: '#6b7280' }}>{t('dropPdfHere')}</span>
                )}
              </label>
            </div>
          )}

          {mode === 'text' && (
            <div style={{ marginBottom: '1rem' }}>
              <div className="form-field" style={{ marginBottom: '0.75rem' }}>
                <label className="form-label" htmlFor="assignment-title">
                  {t('assignmentTitleOptional')}
                </label>
                <input
                  id="assignment-title"
                  className="form-input"
                  type="text"
                  value={pastedTitle}
                  onChange={(e) => setPastedTitle(e.target.value)}
                  placeholder={t('assignmentTitlePlaceholder')}
                />
              </div>
              <div className="form-field">
                <label className="form-label" htmlFor="assignment-content">
                  {t('assignmentContent')}
                </label>
                <textarea
                  id="assignment-content"
                  className="form-textarea"
                  value={pastedContent}
                  onChange={(e) => setPastedContent(e.target.value)}
                  placeholder={t('assignmentContentPlaceholder')}
                  rows={12}
                  style={{ minHeight: '200px' }}
                />
              </div>
            </div>
          )}

          {error && <p className="error-text">{error}</p>}

          <div className="form-actions">
            <button
              type="button"
              className="secondary-button"
              onClick={() => navigate('/assignments')}
            >
              {t('cancel')}
            </button>
            <button
              type="submit"
              className="primary-button"
              disabled={!canSubmit || loading}
            >
              {loading
                ? t('uploading')
                : mode === 'pdf'
                  ? t('uploadAndParse')
                  : t('createAndAdapt')}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

