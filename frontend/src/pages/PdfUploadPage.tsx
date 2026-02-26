import { useCallback, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { uploadUnitPlanPdf } from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

export function PdfUploadPage() {
  const { t } = useLanguage()
  const navigate = useNavigate()
  const [file, setFile] = useState<File | null>(null)
  const [dragging, setDragging] = useState(false)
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
    if (!file) {
      setError(t('pleaseSelectPdf'))
      return
    }
    setError(null)
    setLoading(true)
    try {
      const result = await uploadUnitPlanPdf(file)
      navigate(`/unit-plans/${result.id}/edit`)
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

  return (
    <div>
      <h1 className="page-title">{t('uploadPdfTitle')}</h1>
      <p className="page-description">{t('uploadPdfDescription')}</p>

      <div className="card">
        <form onSubmit={handleSubmit}>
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
              id="pdf-upload"
            />
            <label htmlFor="pdf-upload" style={{ cursor: 'pointer' }}>
              {file ? (
                <span>{file.name}</span>
              ) : (
                <span style={{ color: '#6b7280' }}>{t('dropPdfHere')}</span>
              )}
            </label>
          </div>

          {error && <p className="error-text">{error}</p>}

          <div className="form-actions">
            <button
              type="button"
              className="secondary-button"
              onClick={() => navigate('/unit-plans')}
            >
              {t('cancel')}
            </button>
            <button
              type="submit"
              className="primary-button"
              disabled={!file || loading}
            >
              {loading ? t('uploading') : t('uploadAndParse')}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
