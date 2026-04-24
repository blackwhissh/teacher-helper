import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import './index.css'
import { AuthProvider, useAuth } from './AuthContext'
import { LanguageProvider } from './LanguageContext'
import { Layout } from './components/Layout'
import { DashboardPage } from './pages/DashboardPage'
import { LoginPage } from './pages/LoginPage'
import { StudentProfileFormPage } from './pages/StudentProfileFormPage'
import { StudentProfilesPage } from './pages/StudentProfilesPage'
import { CustomPromptsPage } from './pages/CustomPromptsPage'
import { PromptFeedbackPage } from './pages/PromptFeedbackPage'
import { PromptFeedbackDetailPage } from './pages/PromptFeedbackDetailPage'

function PrivateRoute({ children }: { children: React.ReactElement }) {
  const { token } = useAuth()
  if (!token) {
    return <Navigate to="/login" replace />
  }
  return children
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <LanguageProvider>
      <AuthProvider>
        <BrowserRouter>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route
            path="/"
            element={
              <PrivateRoute>
                <Layout />
              </PrivateRoute>
            }
          >
            <Route index element={<Navigate to="/dashboard" replace />} />
            <Route path="dashboard" element={<DashboardPage />} />
            <Route path="students" element={<StudentProfilesPage />} />
            <Route path="students/new" element={<StudentProfileFormPage />} />
            <Route path="students/:id/edit" element={<StudentProfileFormPage />} />
            <Route path="custom-prompts" element={<CustomPromptsPage />} />
            <Route path="prompt-feedback" element={<PromptFeedbackPage />} />
            <Route path="prompt-feedback/:feedbackId" element={<PromptFeedbackDetailPage />} />
          </Route>
          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Routes>
        </BrowserRouter>
      </AuthProvider>
    </LanguageProvider>
  </StrictMode>,
)
