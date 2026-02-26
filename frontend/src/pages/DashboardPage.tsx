import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

export function DashboardPage() {
  const { t } = useLanguage()
  return (
    <div>
      <h1 className="page-title">{t('dashboardTitle')}</h1>
      <p className="page-description">{t('dashboardDescription')}</p>
      <div className="card">
        <div className="card-header">
          <div>
            <div className="card-title">{t('nextSteps')}</div>
            <div className="card-subtitle">{t('nextStepsSubtitle')}</div>
          </div>
        </div>
        <ul style={{ margin: 0, paddingLeft: '1.2rem', fontSize: '0.9rem', color: '#374151' }}>
          <li>{t('dashboardBullet1')}</li>
          <li>{t('dashboardBullet2')}</li>
          <li>{t('dashboardBullet3')}</li>
        </ul>
      </div>
    </div>
  )
}

