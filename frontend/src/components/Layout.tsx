import { Link, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../AuthContext'
import { useLanguage } from '../LanguageContext'
import './Layout.css'

export function Layout() {
  const { user, logout } = useAuth()
  const { language, setLanguage, t } = useLanguage()
  const navigate = useNavigate()

  const handleLogout = () => {
    logout()
    navigate('/login')
  }

  return (
    <div className="app-shell">
      <a href="#main-content" className="skip-link">
        Skip to main content
      </a>
      <header className="app-header" role="banner">
        <div className="app-header-left">
          <span className="app-logo">{t('appName')}</span>
          <nav className="app-nav" aria-label="Main navigation">
            <Link to="/dashboard">{t('navDashboard')}</Link>
            <Link to="/students">{t('navStudents')}</Link>
            <Link to="/unit-plans">{t('navUnitPlans')}</Link>
            <Link to="/assignments">{t('navAssignments')}</Link>
            <Link to="/custom-prompts">{t('navCustomPrompts')}</Link>
          </nav>
        </div>
        <div className="app-header-right">
          <div className="lang-switcher" role="group" aria-label="Language">
            <button
              type="button"
              onClick={() => setLanguage('EN')}
              aria-pressed={language === 'EN'}
              aria-label="English"
            >
              EN
            </button>
            <button
              type="button"
              onClick={() => setLanguage('KA')}
              aria-pressed={language === 'KA'}
              aria-label="Georgian"
            >
              KA
            </button>
          </div>
          {user && (
            <>
              <span className="user-label" title={user.fullName}>
                {user.fullName}
              </span>
              <button
                type="button"
                className="secondary-button"
                onClick={handleLogout}
                aria-label={t('logOut')}
              >
                {t('logOut')}
              </button>
            </>
          )}
        </div>
      </header>
      <main id="main-content" className="app-main" role="main">
        <Outlet />
      </main>
    </div>
  )
}

