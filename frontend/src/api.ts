import axios from 'axios'

const configuredApiUrl = import.meta.env.VITE_API_URL?.trim()
const BASE_URL = configuredApiUrl || (import.meta.env.PROD ? '' : 'http://localhost:8080')

const api = axios.create({
  baseURL: BASE_URL,
  headers: { 'Content-Type': 'application/json' },
})

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('authToken')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// Auth
export interface LoginRequest {
  email: string
  password: string
}

export interface UserSummary {
  id: number
  email: string
  fullName: string
  schoolId: string | null
  enabled: boolean
  roles: string[]
}

export async function login(credentials: LoginRequest): Promise<{ token: string; user: UserSummary }> {
  const { data } = await api.post<{ token: string; user: UserSummary }>('/auth/login', credentials)
  return data
}

// Unit plan structured content
export interface Subheading {
  name: string
  content: string | null
}

export interface Heading {
  name: string
  content: string | null
  subheadings: Subheading[] | null
}

export interface Section {
  id: string
  name: string
  content: string | null
  headings: Heading[] | null
}

export interface UnitPlanStructuredContent {
  title: string
  sections: Section[] | null
}

// Unit plan
export interface UnitPlan {
  id: number
  title: string
  program: string
  subject: string
  gradeYear: string
  duration: string | null
  structuredContent: UnitPlanStructuredContent | null
  pdfSourceId: number | null
  createdAt: string
  updatedAt: string
}

export interface UnitPlanCreateRequest {
  title: string
  program: string
  subject: string
  gradeYear: string
  duration?: string | null
  structuredContent?: UnitPlanStructuredContent | null
}

export interface UnitPlanUpdateRequest {
  title?: string
  program?: string
  subject?: string
  gradeYear?: string
  duration?: string | null
  structuredContent?: UnitPlanStructuredContent | null
}

export interface UnitPlanUploadResponse {
  id: number
  title: string
  message: string
}

export async function listUnitPlans(): Promise<UnitPlan[]> {
  const { data } = await api.get<UnitPlan[]>('/api/unit-plans')
  return data
}

export async function getUnitPlan(id: number): Promise<UnitPlan> {
  const { data } = await api.get<UnitPlan>(`/api/unit-plans/${id}`)
  return data
}

export async function createUnitPlan(request: UnitPlanCreateRequest): Promise<UnitPlan> {
  const { data } = await api.post<UnitPlan>('/api/unit-plans', request)
  return data
}

export async function updateUnitPlan(id: number, request: UnitPlanUpdateRequest): Promise<UnitPlan> {
  const { data } = await api.put<UnitPlan>(`/api/unit-plans/${id}`, request)
  return data
}

export async function deleteUnitPlan(id: number): Promise<void> {
  await api.delete(`/api/unit-plans/${id}`)
}

export async function uploadUnitPlanPdf(file: File): Promise<UnitPlanUploadResponse> {
  const formData = new FormData()
  formData.append('file', file)
  const { data } = await api.post<UnitPlanUploadResponse>('/api/unit-plans/upload-pdf', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return data
}

export async function uploadAssignmentPdf(file: File): Promise<UnitPlanUploadResponse> {
  const formData = new FormData()
  formData.append('file', file)
  const { data } = await api.post<UnitPlanUploadResponse>('/api/unit-plans/upload-assignment-pdf', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return data
}

export async function listAssignments(): Promise<UnitPlan[]> {
  const { data } = await api.get<UnitPlan[]>('/api/unit-plans', { params: { type: 'ASSIGNMENT' } })
  return data
}

export interface CreateAssignmentFromTextRequest {
  title?: string
  content: string
}

export async function createAssignmentFromText(
  request: CreateAssignmentFromTextRequest
): Promise<UnitPlanUploadResponse> {
  const { data } = await api.post<UnitPlanUploadResponse>(
    '/api/unit-plans/create-assignment-from-text',
    request
  )
  return data
}

// Student profiles
export interface StudentProfile {
  id: number
  studentName: string
  program: string
  gradeYear: string
  primaryCondition: string
  strengths: string | null
  interests: string | null
  learningStyles: string | null
  accommodations: string | null
  notesForAi: string | null
  preferredLanguage: string
  teacherId: number
  schoolId: string | null
  createdAt: string
  updatedAt: string
}

export interface StudentProfileCreateUpdateRequest {
  studentName: string
  program: string
  gradeYear: string
  primaryCondition: string
  strengths?: string
  interests?: string
  learningStyles?: string
  accommodations?: string
  notesForAi?: string
  preferredLanguage: string
}

export async function listStudentProfiles(): Promise<StudentProfile[]> {
  const { data } = await api.get<StudentProfile[]>('/api/student-profiles')
  return data
}

export async function getStudentProfile(id: number): Promise<StudentProfile> {
  const { data } = await api.get<StudentProfile>(`/api/student-profiles/${id}`)
  return data
}

export async function createStudentProfile(request: StudentProfileCreateUpdateRequest): Promise<StudentProfile> {
  const { data } = await api.post<StudentProfile>('/api/student-profiles', request)
  return data
}

export async function updateStudentProfile(
  id: number,
  request: StudentProfileCreateUpdateRequest
): Promise<StudentProfile> {
  const { data } = await api.put<StudentProfile>(`/api/student-profiles/${id}`, request)
  return data
}

export async function deleteStudentProfile(id: number): Promise<void> {
  await api.delete(`/api/student-profiles/${id}`)
}

// Adaptation
export interface AdaptInternalUnitRequest {
  unitPlanId: number
  studentProfileIds: number[]
  preferredLanguage?: string
  analysisModel?: string | null
  translationModel?: string | null
}

export type MaterialType = 'NARRATIVE' | 'EXPOSITORY' | 'PROCEDURAL'

export interface CustomPromptRequest {
  studentProfileId?: number | null
  preferredLanguage?: string
  creativityMode?: 'strict' | 'balanced' | 'creative'
  material: string
  taskPrompt: string
  readyMadePromptId?: string | null
  analysisModel?: string | null
  translationModel?: string | null
  materialType?: MaterialType | null
}

export interface AdaptedActivity {
  originalActivitySummary: string
  adaptedDescription: string
  supports: string[]
  timingAdjustments: string | null
  groupingSuggestions: string | null
}

export interface AdaptedAssessment {
  originalAssessmentSummary: string
  adaptedTaskDescription: string
  formatChanges: string[]
  timeAccommodations: string | null
}

export interface AdaptedUnitPlanResponse {
  id: number | null
  unitPlanId: number
  studentProfileId: number
  studentName: string | null
  preferredLanguage: string
  adaptationSummary: string | null
  adaptedOverview: string | null
  adaptedActivities: AdaptedActivity[]
  adaptedAssessments: AdaptedAssessment[]
  generalRecommendations: string[]
  errorMessage: string | null
  createdAt: string | null
  modelUsed?: string | null
  modelRole?: string | null
}

export interface AdaptInternalUnitResponse {
  unitPlanId: number
  unitTitle: string
  adaptations: AdaptedUnitPlanResponse[]
}

export interface CustomPromptResponse {
  studentProfileId: number | null
  studentName: string | null
  preferredLanguage: string
  taskPrompt: string
  generatedContent: string | null
  errorMessage: string | null
  verificationReport: CustomPromptVerificationReport | null
  correlationId?: string | null
  promptVersion?: string | null
  modelUsed?: string | null
  modelRole?: string | null
}

export interface CustomPromptVerificationReport {
  attempts: number
  passed: boolean
  deterministicIssues: string[]
  judgeIssues: string[]
  missingDimensions: string[]
  lastFeedback: string | null
  attemptDiagnostics?: Array<{
    attemptNumber: number
    phase: string
    passed: boolean
    categories: string[]
  }>
  failureCategoryCounts?: Record<string, number>
  topFailureCategories?: string[]
  finalFailureType?: string
  deterministicFailureCount?: number
  judgeFailureCount?: number
  modelUsed?: string | null
  modelRole?: string | null
}

export type PromptFeedbackVerdict = 'GOOD' | 'NEEDS_IMPROVEMENT'
export type PromptFeedbackReasonTag =
  | 'TOO_GENERIC'
  | 'WRONG_LANGUAGE'
  | 'MISSED_TASK'
  | 'FORMATTING'
  | 'OTHER'

export interface CustomPromptFeedbackRequest {
  correlationId: string
  studentProfileId?: number | null
  preferredLanguage?: string
  creativityMode?: string
  promptVersion: string
  promptHash: string
  outputHash: string
  verdict: PromptFeedbackVerdict
  reasonTags?: PromptFeedbackReasonTag[]
  comment?: string | null
  verificationSnapshot?: CustomPromptVerificationReport | null
  createdAt?: string
}

export interface CustomPromptFeedbackResponse {
  feedbackId: string | null
  accepted: boolean
  message: string
}

export interface PromptFeedbackApprovalRate {
  promptVersion: string
  totalFeedback: number
  goodCount: number
  approvalRatePercent: number
}

export interface PromptFeedbackNegativeByLanguage {
  preferredLanguage: string
  negativeFeedback: number
}

export interface PromptFeedbackNegativeByReasonTag {
  reasonTag: PromptFeedbackReasonTag
  negativeFeedback: number
}

export interface PromptFeedbackListItem {
  feedbackId: string
  correlationId: string
  studentProfileId: number | null
  preferredLanguage: string
  creativityMode: string
  promptVersion: string
  verdict: PromptFeedbackVerdict
  reasonTags: PromptFeedbackReasonTag[]
  comment: string | null
  createdAt: string
  modelUsed?: string | null
  modelRole?: string | null
}

export interface PromptFeedbackPageResponse {
  items: PromptFeedbackListItem[]
  page: number
  size: number
  totalPages: number
  totalItems: number
}

export interface PromptFeedbackDetailResponse {
  feedbackId: string
  correlationId: string
  studentProfileId: number | null
  preferredLanguage: string
  creativityMode: string
  promptVersion: string
  verdict: PromptFeedbackVerdict
  reasonTags: PromptFeedbackReasonTag[]
  comment: string | null
  taskPrompt: string
  generatedContent: string
  verificationSnapshotJson: string
  createdAt: string
  modelUsed?: string | null
  modelRole?: string | null
}

export interface CustomPromptFeedbackAnalyticsResponse {
  approvalRateByPromptVersion: PromptFeedbackApprovalRate[]
  negativeFeedbackByLanguage: PromptFeedbackNegativeByLanguage[]
  topNegativeReasonTags: PromptFeedbackNegativeByReasonTag[]
}

export interface CustomPromptPdfRequest {
  studentProfileId?: number | null
  preferredLanguage?: string
  taskPrompt?: string
  generatedContent: string
}

export async function adaptInternalUnit(request: AdaptInternalUnitRequest): Promise<AdaptInternalUnitResponse> {
  const { data } = await api.post<AdaptInternalUnitResponse>('/api/adaptations/internal', request)
  return data
}

export async function runCustomPrompt(request: CustomPromptRequest): Promise<CustomPromptResponse> {
  const { data } = await api.post<CustomPromptResponse>('/api/adaptations/custom', request)
  return data
}

export async function downloadCustomPromptPdf(request: CustomPromptPdfRequest): Promise<Blob> {
  const { data } = await api.post('/api/adaptations/custom/download-pdf', request, {
    responseType: 'blob',
  })
  return data
}

export async function submitCustomPromptFeedback(
  request: CustomPromptFeedbackRequest
): Promise<CustomPromptFeedbackResponse> {
  const { data } = await api.post<CustomPromptFeedbackResponse>('/api/adaptations/custom/feedback', request)
  return data
}

export async function getCustomPromptFeedbackAnalytics(): Promise<CustomPromptFeedbackAnalyticsResponse> {
  const { data } = await api.get<CustomPromptFeedbackAnalyticsResponse>(
    '/api/adaptations/custom/feedback/analytics'
  )
  return data
}

export async function listCustomPromptFeedback(page = 0, size = 10): Promise<PromptFeedbackPageResponse> {
  const { data } = await api.get<PromptFeedbackPageResponse>('/api/adaptations/custom/feedback', {
    params: { page, size },
  })
  return data
}

export async function getCustomPromptFeedbackDetail(
  feedbackId: string
): Promise<PromptFeedbackDetailResponse> {
  const { data } = await api.get<PromptFeedbackDetailResponse>(
    `/api/adaptations/custom/feedback/${feedbackId}`
  )
  return data
}

export async function getAdaptationsForUnit(unitPlanId: number): Promise<AdaptedUnitPlanResponse[]> {
  const { data } = await api.get<AdaptedUnitPlanResponse[]>(`/api/adaptations/unit/${unitPlanId}`)
  return data
}

export async function deleteAdaptation(id: number): Promise<void> {
  await api.delete(`/api/adaptations/${id}`)
}

export async function getAdaptation(id: number): Promise<AdaptedUnitPlanResponse> {
  const { data } = await api.get<AdaptedUnitPlanResponse>(`/api/adaptations/${id}`)
  return data
}

export async function downloadAdaptationPdf(id: number): Promise<Blob> {
  const { data } = await api.get(`/api/adaptations/${id}/download-pdf`, {
    responseType: 'blob',
  })
  return data
}

export interface AiModelProfile {
  defaultModel: string
  options: string[]
}

export interface AiModelsCatalog {
  analysis: AiModelProfile
  translation: AiModelProfile
}

export async function listAiModels(): Promise<AiModelsCatalog> {
  const { data } = await api.get<AiModelsCatalog>('/api/ai/models')
  return data
}
