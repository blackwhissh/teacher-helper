import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  deleteStudentProfile,
  listStudentProfiles,
  type StudentProfile,
} from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

export function StudentProfilesPage() {
  const { t } = useLanguage()
  const [profiles, setProfiles] = useState<StudentProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const navigate = useNavigate()

  useEffect(() => {
    const load = async () => {
      try {
        const data = await listStudentProfiles()
        setProfiles(data)
      } catch (err) {
        console.error(err)
        setError(t('couldNotLoadProfiles'))
      } finally {
        setLoading(false)
      }
    }
    void load()
  }, [t])

  const handleDelete = async (id: number) => {
    const confirmed = window.confirm(t('deleteProfileConfirm'))
    if (!confirmed) return
    try {
      await deleteStudentProfile(id)
      setProfiles((prev) => prev.filter((p) => p.id !== id))
    } catch (err) {
      console.error(err)
      alert(t('deleteProfileFailed'))
    }
  }

  return (
    <div>
      <h1 className="page-title">{t('studentsTitle')}</h1>
      <p className="page-description">{t('studentsDescription')}</p>
      <div className="card">
        <div className="card-header">
          <div>
            <div className="card-title">{t('studentProfiles')}</div>
            <div className="card-subtitle">{t('studentProfilesSubtitle')}</div>
          </div>
          <button
            type="button"
            className="primary-button"
            onClick={() => navigate('/students/new')}
          >
            {t('createProfile')}
          </button>
        </div>

        {loading && <div className="empty-state">{t('loadingProfiles')}</div>}
        {error && !loading && <div className="error-text">{error}</div>}
        {!loading && !error && profiles.length === 0 && (
          <div className="empty-state">{t('noProfiles')}</div>
        )}
        {!loading && !error && profiles.length > 0 && (
          <div className="table-wrapper">
            <table className="table">
              <thead>
                <tr>
                  <th>{t('name')}</th>
                  <th>{t('program')}</th>
                  <th>{t('gradeYear')}</th>
                  <th>{t('primaryCondition')}</th>
                  <th>{t('preferredLanguageLabel')}</th>
                  <th>{t('actions')}</th>
                </tr>
              </thead>
              <tbody>
                {profiles.map((p) => (
                  <tr key={p.id}>
                    <td>{p.studentName}</td>
                    <td>{p.program}</td>
                    <td>{p.gradeYear}</td>
                    <td>{p.primaryCondition}</td>
                    <td>
                      <span className="tag">{p.preferredLanguage}</span>
                    </td>
                    <td>
                      <div style={{ display: 'flex', gap: '0.5rem' }}>
                        <Link to={`/students/${p.id}/edit`} className="primary-button" style={{ padding: '0.3rem 0.75rem', fontSize: '0.8rem' }}>
                          {t('edit')}
                        </Link>
                        <button
                          type="button"
                          className="secondary-button"
                          style={{ padding: '0.3rem 0.75rem', fontSize: '0.8rem', color: '#b91c1c', borderColor: '#fecaca' }}
                          onClick={() => handleDelete(p.id)}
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

