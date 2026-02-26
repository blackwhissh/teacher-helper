import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { deleteUnitPlan, listUnitPlans, type UnitPlan } from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

export function UnitPlansPage() {
  const { t } = useLanguage()
  const [unitPlans, setUnitPlans] = useState<UnitPlan[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const navigate = useNavigate()

  useEffect(() => {
    const load = async () => {
      try {
        const data = await listUnitPlans()
        setUnitPlans(data)
      } catch (err) {
        console.error(err)
        setError(t('couldNotLoadUnitPlans'))
      } finally {
        setLoading(false)
      }
    }
    void load()
  }, [t])

  const sourceLabel = (unit: UnitPlan) => (unit.pdfSourceId ? t('fromPdf') : t('internal'))

  const handleDelete = async (id: number, title: string) => {
    if (!window.confirm(t('deleteUnitConfirm').replace('{title}', title))) {
      return
    }
    try {
      await deleteUnitPlan(id)
      setUnitPlans((prev) => prev.filter((u) => u.id !== id))
    } catch (err) {
      console.error(err)
      setError(t('couldNotDeleteUnit'))
    }
  }

  return (
    <div>
      <h1 className="page-title">{t('unitPlansTitle')}</h1>
      <p className="page-description">{t('unitPlansDescription')}</p>

      <div className="card">
        <div className="card-header">
          <div>
            <div className="card-title">{t('yourUnitPlans')}</div>
            <div className="card-subtitle">{t('yourUnitPlansSubtitle')}</div>
          </div>
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button
              type="button"
              className="secondary-button"
              onClick={() => navigate('/unit-plans/upload')}
            >
              {t('uploadPdf')}
            </button>
            <button
              type="button"
              className="primary-button"
              onClick={() => navigate('/unit-plans/new')}
            >
              {t('createInternalUnit')}
            </button>
          </div>
        </div>

        {loading && <div className="empty-state">{t('loadingUnitPlans')}</div>}
        {error && !loading && <div className="error-text">{error}</div>}
        {!loading && !error && unitPlans.length === 0 && (
          <div className="empty-state">{t('noUnitPlans')}</div>
        )}
        {!loading && !error && unitPlans.length > 0 && (
          <div className="table-wrapper">
            <table className="table">
              <thead>
                <tr>
                  <th>{t('tableTitle')}</th>
                  <th>{t('program')}</th>
                  <th>{t('subject')}</th>
                  <th>{t('gradeYear')}</th>
                  <th>{t('source')}</th>
                  <th>{t('actions')}</th>
                </tr>
              </thead>
              <tbody>
                {unitPlans.map((u) => (
                  <tr key={u.id}>
                    <td>{u.title}</td>
                    <td>{u.program}</td>
                    <td>{u.subject}</td>
                    <td>{u.gradeYear}</td>
                    <td>
                      <span className="tag">{sourceLabel(u)}</span>
                    </td>
                    <td>
                      <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
                        <Link
                          to={`/unit-plans/${u.id}/edit`}
                          className="primary-button"
                          style={{ padding: '0.3rem 0.75rem', fontSize: '0.8rem' }}
                        >
                          {t('viewEdit')}
                        </Link>
                        <Link
                          to={`/unit-plans/${u.id}/adapt`}
                          className="secondary-button"
                          style={{ padding: '0.3rem 0.75rem', fontSize: '0.8rem' }}
                        >
                          {t('adaptToStudents')}
                        </Link>
                        <button
                          type="button"
                          className="secondary-button"
                          style={{
                            padding: '0.3rem 0.75rem',
                            fontSize: '0.8rem',
                            color: '#b91c1c',
                            borderColor: '#fecaca',
                          }}
                          onClick={() => handleDelete(u.id, u.title)}
                        >
                          {t('delete')}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  )
}

