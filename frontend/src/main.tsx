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
import { UnitPlanFormPage } from './pages/UnitPlanFormPage'
import { UnitPlansPage } from './pages/UnitPlansPage'
import { PdfUploadPage } from './pages/PdfUploadPage'
import { AdaptUnitPage } from './pages/AdaptUnitPage'
import { AssignmentsPage } from './pages/AssignmentsPage'
import { AssignmentUploadPage } from './pages/AssignmentUploadPage'
import { CustomPromptsPage } from './pages/CustomPromptsPage'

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
            <Route path="unit-plans" element={<UnitPlansPage />} />
            <Route path="unit-plans/new" element={<UnitPlanFormPage />} />
            <Route path="unit-plans/:id/edit" element={<UnitPlanFormPage />} />
            <Route path="unit-plans/:id/adapt" element={<AdaptUnitPage />} />
            <Route path="unit-plans/upload" element={<PdfUploadPage />} />
            <Route path="assignments" element={<AssignmentsPage />} />
            <Route path="assignments/upload" element={<AssignmentUploadPage />} />
            <Route path="assignments/:id/edit" element={<UnitPlanFormPage />} />
            <Route path="assignments/:id/adapt" element={<AdaptUnitPage />} />
            <Route path="custom-prompts" element={<CustomPromptsPage />} />
          </Route>
          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Routes>
        </BrowserRouter>
      </AuthProvider>
    </LanguageProvider>
  </StrictMode>,
)
