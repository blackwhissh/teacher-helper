import { useEffect, useRef, useState } from 'react'
import {
  downloadCustomPromptPdf,
  listStudentProfiles,
  runCustomPrompt,
  submitCustomPromptFeedback,
  type CustomPromptVerificationReport,
  type PromptFeedbackReasonTag,
  type StudentProfile,
} from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

type ScreenshotQueueItem = {
  id: string
  file: File
}

function newScreenshotItemId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `img-${Date.now()}-${Math.random().toString(36).slice(2, 11)}`
}

function screenshotItemsFromFiles(files: File[]): ScreenshotQueueItem[] {
  return files.map((file) => ({ id: newScreenshotItemId(), file }))
}

type PickImagesWithOrderResult =
  | { kind: 'ok'; files: File[] }
  | { kind: 'cancelled' }
  | { kind: 'fallback' }

type ShowOpenFilePickerFn = (options: {
  multiple?: boolean
  types?: Array<{ description: string; accept: Record<string, string[]> }>
}) => Promise<FileSystemFileHandle[]>

/**
 * Chromium-based browsers return handles in the order the user selected files.
 * Fallback: caller uses <input type="file" multiple> (order is often alphabetical).
 */
async function pickImageFilesWithSelectionOrder(): Promise<PickImagesWithOrderResult> {
  if (typeof window === 'undefined' || !window.isSecureContext) {
    return { kind: 'fallback' }
  }
  const showOpen = (window as unknown as { showOpenFilePicker?: ShowOpenFilePickerFn })
    .showOpenFilePicker
  if (typeof showOpen !== 'function') {
    return { kind: 'fallback' }
  }
  try {
    const handles = await showOpen({
      multiple: true,
      types: [
        {
          description: 'Images',
          accept: {
            'image/jpeg': ['.jpg', '.jpeg', '.jpe'],
            'image/png': ['.png'],
            'image/gif': ['.gif'],
            'image/webp': ['.webp'],
            'image/bmp': ['.bmp'],
            'image/tiff': ['.tif', '.tiff'],
          },
        },
      ],
    })
    const files = await Promise.all(handles.map((h) => h.getFile()))
    const images = files.filter((f) => f.type.startsWith('image/'))
    return { kind: 'ok', files: images }
  } catch (e) {
    const err = e as DOMException
    if (err?.name === 'AbortError') {
      return { kind: 'cancelled' }
    }
    console.warn('[Screenshot] showOpenFilePicker failed', e)
    return { kind: 'fallback' }
  }
}

let ocrWorkerPromise: Promise<any> | null = null

async function getOcrWorker() {
  if (!ocrWorkerPromise) {
    console.log('[OCR] Creating shared worker instance')
    ocrWorkerPromise = (async () => {
      const { createWorker } = await import('tesseract.js')
      console.log('[OCR] tesseract.js module loaded (singleton)')
      const worker = await createWorker(['eng', 'kat'], undefined, {
        logger: (m) => {
          console.log('[OCR] progress', m)
        },
      })
      console.log('[OCR] Shared worker created and initialized with languages')
      return worker
    })()
  }
  return ocrWorkerPromise
}

const DYSLEXIA_ADAPTATION_PROMPT_EN = `Task: using the teacher-provided text above, produce one adapted, student-facing version for a learner with dyslexia.

Scope (strict): only the adapted passage. Integrate structure into the passage itself (short paragraphs, bullets or short numbered lists where they reduce load, brief in-section headings if they help navigation).

Requirements for the passage:
- One main idea per sentence; prefer simple subject–verb–object order; limit embedded clauses and dense punctuation.
- Prefer high-frequency, concrete wording; keep tone supportive, not condescending.
- Preserve the source’s essential learning points and key facts; trim or briefly summarize non-essential detail that increases reading load.

Do not include (not part of this task): glossary or term lists, comprehension or discussion questions, assessments, reading guides (before/during/after), graphic organizer layouts, multisensory activity plans, parent letters, audio/visual implementation plans, or standalone teacher recommendation lists.

Output: the adapted text only—no preamble or postscript explaining your choices.`

const SIMPLIFY_TEXT_PROMPT_EN = `Task: using the teacher-provided text above, rewrite it in simpler, clearer language for students.

Scope (strict): one student-facing simplified version of the same content—prose and light structure only (shorter paragraphs; bullets or short numbered lists only where the source lists items or steps).

Requirements:
- Short sentences, one idea per sentence; plain, high-frequency vocabulary unless a technical term is required for the learning goal.
- Preserve main ideas and key facts; drop or briefly summarize optional detail that does not change the meaning.

Do not add: questions, glossary, activities, assessments, organizers, reading scaffolds, parent notes, or meta-commentary.

Output: the simplified text only.`

const VOCAB_GLOSSARY_PROMPT_EN = `Task: using the teacher-provided text above, build a student-friendly glossary for vocabulary that matters for understanding that text.

Scope (strict): glossary entries only—up to 10–15 terms.

For each term provide: the term; one short literal definition; one example sentence (school- or everyday context). Order from most to least important for this text. Use a clear table-style layout.

Do not: rewrite the passage, add questions, activities, assessments, or teaching commentary beyond the glossary.

Output: the glossary only.`

const GUIDED_QUESTIONS_PROMPT_EN = `Task: using the teacher-provided text above, write 8–10 brief guided comprehension checks for a student with dyslexia.

Scope (strict): numbered items only—each item is one task (question stem + minimal material such as short options, match pairs, sequence to order, or simple diagram labels). Keep all wording in items short; include 1–2 items answerable mainly with a picture, diagram, or symbols.

Do not: rewrite or summarize the passage, add glossary, full lessons, assessments beyond these items, organizers, or parent-facing text.

Output: numbered list only; per item note format (e.g. multiple choice, matching) and options or word bank if needed.`

const ALTERNATIVE_ASSESSMENT_PROMPT_EN = `Task: using the teacher-provided text above, design one assessment for a student with dyslexia that targets the same learning goals as the material, with minimal reading and writing.

Scope (strict): (1) one or two sentences stating what proficiency is measured; (2) 6–10 concrete low text-load items (e.g. multiple choice with short options, matching, sequencing, fill-in with visible word bank, picture- or diagram-based prompts); (3) up to four short bullets on how to administer or allow oral/pointing/selecting responses if useful.

Prefer formats that minimize dense text. Success criteria: one short plain-language line the student can understand.

Do not: rewrite the source text, add a glossary, reading guides, standalone graphic organizer specs, multisensory activity lists, or unrelated commentary.

Output: only those three parts, in that order.`

const STEP_BY_STEP_PROMPT_EN = `Task: using the teacher-provided text above (e.g. homework instructions, project brief, or worksheet directions), break it into a student-facing checklist for a learner with dyslexia.

Scope (strict): 8–12 numbered steps only. One concrete action per step; chronological order; optional brief pause/check/ask-for-help cues where essential.

Do not: rewrite the full source as continuous prose, add comprehension questions, glossary, assessment beyond the checklist, organizers, or extra teaching narrative.

Output: the numbered checklist only.`

const GRAPHIC_ORGANIZERS_PROMPT_EN = `Task: using the teacher-provided text above, specify 2–3 graphic organizers a teacher can draw or print for a student with dyslexia (e.g. story map, cause–effect, timeline, comparison table).

Scope (strict): for each organizer only—name/type; layout (boxes, arrows, columns, etc.); label each region; say what from this text goes where; one short example of a single filled cell or node (not a full rewrite of the text).

Do not: paste a full adapted reading passage, add comprehension question banks, glossary, assessment rubrics, or multisensory lesson plans.

Output: organizer specs only, clearly separated per organizer.`

const READING_GUIDE_PROMPT_EN = `Task: using the teacher-provided text above, write a compact reading guide for a student with dyslexia (teacher-facing wording OK).

Scope (strict), in this order only:
1) Overview: 3–4 sentences (topic, purpose, what to notice).
2) Before reading: 3–5 very short prompts (prior knowledge, purpose, preview)—minimal text in each prompt.
3) During reading: 3–5 very short cues (what to mark or watch for).
4) After reading: 3–5 very short checks (choose, match, draw, or brief oral/written answer).

Do not: reproduce or rewrite the full passage, add glossary tables, formal assessment sections, graphic organizer blueprints, multisensory schemes, or parent notes.

Output: those four labeled sections only.`

const MULTISENSORY_ACTIVITIES_PROMPT_EN = `Task: using the teacher-provided text above, list 5–7 multisensory follow-up activities for a student with dyslexia (oral, movement, touch, visuals, short games—low sustained reading/writing).

Scope (strict): numbered activities only. Per activity: one-line learning goal; materials (classroom-realistic); teacher steps in 3–5 short lines.

Do not: rewrite the passage, add glossary, formal tests, reading-guide sections, graphic organizer templates, or parent communication.

Output: numbered activity list only.`

const CREATIVITY_MODE_STORAGE_KEY = 'customPromptCreativityMode'

function readStoredCreativityMode(): 'strict' | 'balanced' | 'creative' {
  try {
    const v = localStorage.getItem(CREATIVITY_MODE_STORAGE_KEY)
    if (v === 'strict' || v === 'balanced' || v === 'creative') {
      return v
    }
  } catch {
    /* ignore */
  }
  return 'strict'
}

const PARENT_NOTE_PROMPT_EN = `Task: using the teacher-provided text above only as context, write a brief note home about an adapted reading or learning task for a child with dyslexia.

Scope (strict): one cohesive note parents can read in under a minute—warm, respectful, plain language, no jargon. Include: (a) 2–3 sentences on what the child is working on and why the adaptation helps; (b) 2–3 concrete home supports (e.g. read-aloud, text-to-speech, talk through visuals, encourage effort).

Do not: paste the student text, add lesson plans, questions, assessments, glossary, organizers, or classroom-only logistics unrelated to supporting the child at home.

Output: the note body only—no subject line unless one short line is needed.`

const READY_MADE_PROMPTS = [
  {
    id: 'dyslexiaAdaptation',
    prompt: DYSLEXIA_ADAPTATION_PROMPT_EN,
    titleKey: 'promptDyslexiaAdaptationTitle',
    descriptionKey: 'promptDyslexiaAdaptationDescription',
  },
  {
    id: 'simplifyText',
    prompt: SIMPLIFY_TEXT_PROMPT_EN,
    titleKey: 'promptSimplifyTextTitle',
    descriptionKey: 'promptSimplifyTextDescription',
  },
  {
    id: 'vocabularyGlossary',
    prompt: VOCAB_GLOSSARY_PROMPT_EN,
    titleKey: 'promptVocabularyGlossaryTitle',
    descriptionKey: 'promptVocabularyGlossaryDescription',
  },
  {
    id: 'guidedQuestions',
    prompt: GUIDED_QUESTIONS_PROMPT_EN,
    titleKey: 'promptGuidedQuestionsTitle',
    descriptionKey: 'promptGuidedQuestionsDescription',
  },
  {
    id: 'alternativeAssessment',
    prompt: ALTERNATIVE_ASSESSMENT_PROMPT_EN,
    titleKey: 'promptAlternativeAssessmentTitle',
    descriptionKey: 'promptAlternativeAssessmentDescription',
  },
  {
    id: 'stepByStep',
    prompt: STEP_BY_STEP_PROMPT_EN,
    titleKey: 'promptStepByStepTitle',
    descriptionKey: 'promptStepByStepDescription',
  },
  {
    id: 'graphicOrganizers',
    prompt: GRAPHIC_ORGANIZERS_PROMPT_EN,
    titleKey: 'promptGraphicOrganizersTitle',
    descriptionKey: 'promptGraphicOrganizersDescription',
  },
  {
    id: 'readingGuide',
    prompt: READING_GUIDE_PROMPT_EN,
    titleKey: 'promptReadingGuideTitle',
    descriptionKey: 'promptReadingGuideDescription',
  },
  {
    id: 'multisensoryActivities',
    prompt: MULTISENSORY_ACTIVITIES_PROMPT_EN,
    titleKey: 'promptMultisensoryActivitiesTitle',
    descriptionKey: 'promptMultisensoryActivitiesDescription',
  },
  {
    id: 'parentNote',
    prompt: PARENT_NOTE_PROMPT_EN,
    titleKey: 'promptParentNoteTitle',
    descriptionKey: 'promptParentNoteDescription',
  },
] as const

export function CustomPromptsPage() {
  const { t, language } = useLanguage()

  const [profiles, setProfiles] = useState<StudentProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const [preferredLanguage, setPreferredLanguage] = useState('EN')
  const [creativityMode, setCreativityMode] = useState<'strict' | 'balanced' | 'creative'>(readStoredCreativityMode)
  const [customStudentId, setCustomStudentId] = useState<number | null>(null)
  const [customMaterial, setCustomMaterial] = useState('')
  const [customTaskPrompt, setCustomTaskPrompt] = useState('')
  const [customResult, setCustomResult] = useState<string | null>(null)
  const [customSubmitting, setCustomSubmitting] = useState(false)
  const [downloadingPdf, setDownloadingPdf] = useState(false)
  const [customError, setCustomError] = useState<string | null>(null)
  const [customVerificationReport, setCustomVerificationReport] = useState<CustomPromptVerificationReport | null>(null)
  const [customCorrelationId, setCustomCorrelationId] = useState<string | null>(null)
  const [customPromptVersion, setCustomPromptVersion] = useState<string>('strict-v2')
  const [feedbackSubmitting, setFeedbackSubmitting] = useState(false)
  const [feedbackMessage, setFeedbackMessage] = useState<string | null>(null)
  const [negativeReasonTags, setNegativeReasonTags] = useState<PromptFeedbackReasonTag[]>([])
  const [selectedReadyPromptId, setSelectedReadyPromptId] = useState<string | null>(null)

  const [screenshotFiles, setScreenshotFiles] = useState<ScreenshotQueueItem[]>([])
  const screenshotFileInputRef = useRef<HTMLInputElement>(null)
  const materialDragDepthRef = useRef(0)
  const [materialDragActive, setMaterialDragActive] = useState(false)
  const [ocrRunning, setOcrRunning] = useState(false)
  const [ocrProgress, setOcrProgress] = useState<{ current: number; total: number } | null>(null)
  const [ocrError, setOcrError] = useState<string | null>(null)
  const [ocrWarning, setOcrWarning] = useState<string | null>(null)

  const handleApplyReadyMadePrompt = (id: string, content: string) => {
    setSelectedReadyPromptId(id)
    setCustomTaskPrompt(content)
  }

  /**
   * Append images in the order given (selection order when using showOpenFilePicker on Chromium).
   */
  const appendScreenshotFiles = (files: FileList | File[] | null) => {
    if (!files || files.length === 0) {
      return
    }
    const list = Array.from(files as FileList | File[])
    const images = list.filter((f) => f.type.startsWith('image/'))
    if (images.length === 0) {
      return
    }
    const newItems = screenshotItemsFromFiles(images)
    setScreenshotFiles((prev) => [...prev, ...newItems])
    setOcrError(null)
    setOcrWarning(null)
    if (screenshotFileInputRef.current) {
      screenshotFileInputRef.current.value = ''
    }
  }

  const handleScreenshotChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    appendScreenshotFiles(e.target.files)
  }

  const handleScreenshotChooseClick = async () => {
    const result = await pickImageFilesWithSelectionOrder()
    if (result.kind === 'cancelled') {
      return
    }
    if (result.kind === 'fallback') {
      screenshotFileInputRef.current?.click()
      return
    }
    if (result.files.length === 0) {
      return
    }
    appendScreenshotFiles(result.files)
  }

  const handleClearScreenshotFiles = () => {
    setScreenshotFiles([])
    setOcrError(null)
    setOcrWarning(null)
    if (screenshotFileInputRef.current) {
      screenshotFileInputRef.current.value = ''
    }
  }

  const moveScreenshotItem = (index: number, delta: -1 | 1) => {
    setScreenshotFiles((prev) => {
      const j = index + delta
      if (j < 0 || j >= prev.length) {
        return prev
      }
      const next = [...prev]
      const a = next[index]
      const b = next[j]
      if (!a || !b) {
        return prev
      }
      next[index] = b
      next[j] = a
      return next
    })
  }

  const handleMaterialDragEnter = (e: React.DragEvent) => {
    e.preventDefault()
    e.stopPropagation()
    if (![...e.dataTransfer.types].includes('Files')) {
      return
    }
    materialDragDepthRef.current += 1
    setMaterialDragActive(true)
  }

  const handleMaterialDragLeave = (e: React.DragEvent) => {
    e.preventDefault()
    e.stopPropagation()
    materialDragDepthRef.current -= 1
    if (materialDragDepthRef.current <= 0) {
      materialDragDepthRef.current = 0
      setMaterialDragActive(false)
    }
  }

  const handleMaterialDragOver = (e: React.DragEvent) => {
    e.preventDefault()
    e.stopPropagation()
    if ([...e.dataTransfer.types].includes('Files')) {
      e.dataTransfer.dropEffect = 'copy'
    }
  }

  const handleMaterialDrop = (e: React.DragEvent) => {
    e.preventDefault()
    e.stopPropagation()
    materialDragDepthRef.current = 0
    setMaterialDragActive(false)
    appendScreenshotFiles(e.dataTransfer.files)
  }

  const handleExtractTextFromScreenshot = async () => {
    if (screenshotFiles.length === 0) {
      setOcrError(t('screenshotRequired'))
      return
    }

    const recognizeOpts = {
      // Allow Latin (for English) + Georgian mkhedruli letters and common punctuation.
      tessedit_char_whitelist:
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 აბგდევზთიკლმნოპჟრსტუფქღყშჩცძწჭხჯჰ.,;:!?\"'()[]{}-–—«»",
      tessedit_pageseg_mode: '6' as const,
      user_defined_dpi: '300',
    }

    console.log('[OCR] Starting OCR batch', {
      count: screenshotFiles.length,
      names: screenshotFiles.map((q) => q.file.name),
    })

    setOcrRunning(true)
    setOcrError(null)
    setOcrWarning(null)

    const textsInOrder: string[] = []
    let emptyCount = 0

    try {
      const worker = await getOcrWorker()

      for (let i = 0; i < screenshotFiles.length; i++) {
        const file = screenshotFiles[i].file
        setOcrProgress({ current: i + 1, total: screenshotFiles.length })

        console.log('[OCR] recognize() start', {
          index: i + 1,
          of: screenshotFiles.length,
          name: file.name,
          size: file.size,
          type: file.type,
        })

        const {
          data: { text },
        } = await worker.recognize(file, {}, recognizeOpts)

        const cleaned = text?.trim() ?? ''
        if (!cleaned) {
          emptyCount += 1
          console.log('[OCR] No text in image', { index: i + 1, name: file.name })
          textsInOrder.push('')
        } else {
          textsInOrder.push(cleaned)
        }
      }

      const merged = textsInOrder
        .map((s) => s.trim())
        .filter((s) => s.length > 0)
        .join('\n\n')

      if (!merged) {
        setOcrError(t('screenshotNoTextFound'))
        return
      }

      if (emptyCount > 0) {
        setOcrWarning(
          t('screenshotPartialNoText').replace('{count}', String(emptyCount))
        )
      }

      console.log('[OCR] Batch complete', {
        images: screenshotFiles.length,
        emptyCount,
        mergedLength: merged.length,
      })

      setCustomMaterial((prev) => {
        const existing = prev.trim()
        if (!existing) return merged
        return `${existing}\n\n${merged}`
      })
    } catch (err) {
      console.error('[OCR] Error during OCR', err)
      setOcrError(t('screenshotOcrFailed'))
    } finally {
      console.log('[OCR] Finished OCR flow')
      setOcrRunning(false)
      setOcrProgress(null)
    }
  }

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

  useEffect(() => {
    try {
      localStorage.setItem(CREATIVITY_MODE_STORAGE_KEY, creativityMode)
    } catch {
      /* ignore */
    }
  }, [creativityMode])

  const handleCustomSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    const startedAt = Date.now()
    console.groupCollapsed('[CustomPrompt][Generate] Clicked')
    console.log('[CustomPrompt][Generate] Current form state', {
      customStudentId,
      preferredLanguage,
      customMaterial,
      customTaskPrompt,
      creativityMode,
      customMaterialLength: customMaterial.length,
      customTaskPromptLength: customTaskPrompt.length,
      hasExistingResult: Boolean(customResult?.trim()),
      profilesCount: profiles.length,
    })
    if (!customMaterial.trim()) {
      console.warn('[CustomPrompt][Generate] Validation failed: missing material')
      setCustomError(t('customMaterialRequired'))
      console.groupEnd()
      return
    }
    if (!customTaskPrompt.trim()) {
      console.warn('[CustomPrompt][Generate] Validation failed: missing task prompt')
      setCustomError(t('customTaskPromptRequired'))
      console.groupEnd()
      return
    }
    setCustomError(null)
    setCustomVerificationReport(null)
    setCustomCorrelationId(null)
    setFeedbackMessage(null)
    setNegativeReasonTags([])
    setCustomSubmitting(true)
    try {
      const studentProfileIdForApi =
        typeof customStudentId === 'number' && Number.isFinite(customStudentId)
          ? customStudentId
          : null
      const requestPayload = {
        studentProfileId: studentProfileIdForApi,
        preferredLanguage,
        creativityMode,
        material: customMaterial,
        taskPrompt: customTaskPrompt,
      }

      console.log('[CustomPrompt][Generate] Sending request payload', requestPayload)

      const result = await runCustomPrompt(requestPayload)

      console.log('[CustomPrompt][Generate] API response', result)
      if (result.errorMessage) {
        console.warn('[CustomPrompt][Generate] Response contains errorMessage', result.errorMessage)
        setCustomError(result.errorMessage)
      } else {
        setCustomError(null)
      }
      setCustomVerificationReport(result.verificationReport ?? null)
      setCustomResult(result.generatedContent ?? '')
      setCustomCorrelationId(result.correlationId ?? null)
      setCustomPromptVersion(result.promptVersion ?? 'strict-v2')
    } catch (err) {
      console.error('[CustomPrompt][Generate] Request failed', err)
      setCustomError(t('couldNotGenerate'))
      setCustomVerificationReport(null)
    } finally {
      console.log('[CustomPrompt][Generate] Finished', {
        elapsedMs: Date.now() - startedAt,
      })
      console.groupEnd()
      setCustomSubmitting(false)
    }
  }

  const makeSha256LikeHash = async (value: string): Promise<string> => {
    const input = value.trim()
    if (!input) {
      return 'sha256:empty'
    }
    if (typeof crypto !== 'undefined' && crypto.subtle) {
      const encoded = new TextEncoder().encode(input)
      const digest = await crypto.subtle.digest('SHA-256', encoded)
      const hashArray = Array.from(new Uint8Array(digest))
      const hashHex = hashArray.map((b) => b.toString(16).padStart(2, '0')).join('')
      return `sha256:${hashHex}`
    }
    return `sha256:${btoa(input).slice(0, 24)}`
  }

  const sendFeedback = async (verdict: 'GOOD' | 'NEEDS_IMPROVEMENT') => {
    if (!customResult?.trim()) {
      return
    }
    if (verdict === 'NEEDS_IMPROVEMENT' && negativeReasonTags.length === 0) {
      setFeedbackMessage('Please select at least one reason for negative feedback.')
      return
    }
    setFeedbackSubmitting(true)
    try {
      const promptHash = await makeSha256LikeHash(customTaskPrompt)
      const outputHash = await makeSha256LikeHash(customResult)
      const response = await submitCustomPromptFeedback({
        correlationId: customCorrelationId || crypto.randomUUID(),
        studentProfileId: customStudentId,
        preferredLanguage,
        creativityMode,
        promptVersion: customPromptVersion || 'strict-v2',
        promptHash,
        outputHash,
        verdict,
        reasonTags: verdict === 'GOOD' ? [] : negativeReasonTags,
        verificationSnapshot: customVerificationReport,
        createdAt: new Date().toISOString(),
      })
      setFeedbackMessage(response.message)
    } catch (err) {
      console.error(err)
      setFeedbackMessage('Could not submit feedback.')
    } finally {
      setFeedbackSubmitting(false)
    }
  }

  const toggleReasonTag = (tag: PromptFeedbackReasonTag) => {
    setNegativeReasonTags((prev) =>
      prev.includes(tag) ? prev.filter((x) => x !== tag) : [...prev, tag]
    )
  }

  const handleDownloadCustomPdf = async () => {
    if (!customResult?.trim()) {
      return
    }
    setDownloadingPdf(true)
    try {
      const pdfStudentProfileId =
        typeof customStudentId === 'number' && Number.isFinite(customStudentId)
          ? customStudentId
          : null
      const pdfBlob = await downloadCustomPromptPdf({
        studentProfileId: pdfStudentProfileId,
        preferredLanguage,
        taskPrompt: customTaskPrompt,
        generatedContent: customResult,
      })
      const url = window.URL.createObjectURL(pdfBlob)
      const link = document.createElement('a')
      link.href = url
      link.download =
        pdfStudentProfileId != null ? `custom-prompt-${pdfStudentProfileId}.pdf` : 'custom-prompt.pdf'
      document.body.appendChild(link)
      link.click()
      link.remove()
      window.URL.revokeObjectURL(url)
    } catch (err) {
      console.error(err)
      setCustomError(t('couldNotDownloadPdf'))
    } finally {
      setDownloadingPdf(false)
    }
  }

  return (
    <div>
      <h1 className="page-title">{t('customPromptsTitle')}</h1>
      <p className="page-description">{t('customPromptsDescription')}</p>

      <div className="card">
        {loading ? (
          <div className="empty-state">{t('loadingProfiles')}</div>
        ) : (
          <>
            {error && <div className="error-text">{error}</div>}

            <form className="form-grid" onSubmit={handleCustomSubmit}>
              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <label className="form-label">{t('customStudentForPrompt')}</label>
                <p style={{ fontSize: '0.85rem', color: '#6b7280', margin: '0 0 0.5rem' }}>
                  {t('customStudentForPromptHelp')}
                </p>
                {profiles.length === 0 ? (
                  <p className="empty-state">{t('customPromptNoProfilesHint')}</p>
                ) : (
                  <div
                    style={{
                      border: '1px solid #e5e7eb',
                      borderRadius: '0.75rem',
                      padding: '0.75rem',
                      maxHeight: '220px',
                      overflow: 'auto',
                    }}
                  >
                    <label
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        gap: '0.5rem',
                        padding: '0.35rem 0.25rem',
                        cursor: 'pointer',
                        borderBottom: '1px solid #f3f4f6',
                        marginBottom: '0.35rem',
                      }}
                    >
                      <input
                        type="radio"
                        name="customStudent"
                        checked={customStudentId === null}
                        onChange={() => setCustomStudentId(null)}
                      />
                      <span style={{ fontWeight: 500 }}>{t('customNoSpecificStudent')}</span>
                    </label>
                    {profiles.map((p) => (
                      <label
                        key={p.id}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          gap: '0.5rem',
                          padding: '0.35rem 0.25rem',
                          cursor: 'pointer',
                        }}
                      >
                        <input
                          type="radio"
                          name="customStudent"
                          checked={customStudentId === p.id}
                          onChange={() => setCustomStudentId(p.id)}
                        />
                        <span>
                          <span style={{ fontWeight: 500 }}>{p.studentName}</span>{' '}
                          <span style={{ color: '#6b7280', fontSize: '0.85rem' }}>
                            ({p.program}, {p.gradeYear}, {p.primaryCondition})
                          </span>
                        </span>
                      </label>
                    ))}
                  </div>
                )}
              </div>

              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <label className="form-label" htmlFor="customMaterial">
                  {t('customMaterial')}
                </label>
                <div
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    gap: '0.5rem',
                    marginBottom: '0.5rem',
                  }}
                >
                  <span style={{ fontSize: '0.9rem', color: '#4b5563', fontWeight: 500 }}>
                    {t('screenshotSectionTitle')}
                  </span>
                  <div
                    className={`material-upload-zone${
                      materialDragActive ? ' material-upload-zone--active' : ''
                    }`}
                    onDragEnter={handleMaterialDragEnter}
                    onDragLeave={handleMaterialDragLeave}
                    onDragOver={handleMaterialDragOver}
                    onDrop={handleMaterialDrop}
                  >
                    <input
                      ref={screenshotFileInputRef}
                      id="customPromptScreenshotInput"
                      type="file"
                      accept="image/*"
                      multiple
                      className="file-input-sr-only"
                      tabIndex={-1}
                      aria-hidden="true"
                      onChange={handleScreenshotChange}
                    />
                    <div className="material-upload-main">
                      <svg
                        className="material-upload-icon-svg"
                        width="40"
                        height="40"
                        viewBox="0 0 24 24"
                        fill="none"
                        xmlns="http://www.w3.org/2000/svg"
                        aria-hidden="true"
                      >
                        <path
                          d="M3 16.5v2.25A2.25 2.25 0 005.25 21h13.5A2.25 2.25 0 0021 18.75V16.5m-13.5-9L12 3m0 0l4.5 4.5M12 3v13.5"
                          stroke="currentColor"
                          strokeWidth="1.5"
                          strokeLinecap="round"
                          strokeLinejoin="round"
                        />
                      </svg>
                      <p className="material-upload-lead">{t('screenshotDropzoneLead')}</p>
                      <div className="material-upload-actions">
                        <button
                          type="button"
                          className="primary-button material-upload-choose-btn"
                          onClick={() => void handleScreenshotChooseClick()}
                          aria-describedby="customPromptScreenshotHelp"
                        >
                          {t('screenshotChooseFiles')}
                        </button>
                        {screenshotFiles.length > 0 && (
                          <button
                            type="button"
                            className="secondary-button material-upload-clear-btn"
                            onClick={handleClearScreenshotFiles}
                          >
                            {t('screenshotClearFiles')}
                          </button>
                        )}
                      </div>
                    </div>
                    {screenshotFiles.length > 0 && (
                      <div className="material-upload-selection">
                        <p className="material-upload-count">
                          {screenshotFiles.length === 1
                            ? t('screenshotSelectedOne')
                            : t('screenshotSelectedMany').replace(
                                '{count}',
                                String(screenshotFiles.length)
                              )}
                        </p>
                        {screenshotFiles.length > 1 && (
                          <p className="material-upload-order-hint">{t('screenshotOrderHint')}</p>
                        )}
                        <ol className="material-upload-file-list" aria-label={t('screenshotFileListLabel')}>
                          {screenshotFiles.map((item, i) => (
                            <li key={item.id}>
                              <span className="material-upload-file-order">{i + 1}</span>
                              <span className="material-upload-file-name" title={item.file.name}>
                                {item.file.name}
                              </span>
                              {screenshotFiles.length > 1 && (
                                <div className="material-upload-file-reorder">
                                  <button
                                    type="button"
                                    className="secondary-button material-upload-reorder-btn"
                                    onClick={() => moveScreenshotItem(i, -1)}
                                    disabled={ocrRunning || i === 0}
                                    aria-label={t('screenshotMoveUp')}
                                  >
                                    ↑
                                  </button>
                                  <button
                                    type="button"
                                    className="secondary-button material-upload-reorder-btn"
                                    onClick={() => moveScreenshotItem(i, 1)}
                                    disabled={ocrRunning || i === screenshotFiles.length - 1}
                                    aria-label={t('screenshotMoveDown')}
                                  >
                                    ↓
                                  </button>
                                </div>
                              )}
                            </li>
                          ))}
                        </ol>
                      </div>
                    )}
                    <div className="material-upload-extract">
                      <button
                        type="button"
                        className="secondary-button material-upload-extract-btn"
                        onClick={handleExtractTextFromScreenshot}
                        disabled={ocrRunning || screenshotFiles.length === 0}
                      >
                        {ocrRunning && ocrProgress
                          ? t('screenshotExtractingProgress')
                              .replace('{current}', String(ocrProgress.current))
                              .replace('{total}', String(ocrProgress.total))
                          : ocrRunning
                            ? t('screenshotExtracting')
                            : t('screenshotExtractButton')}
                      </button>
                    </div>
                  </div>
                  <p
                    id="customPromptScreenshotHelp"
                    style={{ fontSize: '0.8rem', color: '#6b7280', margin: '0.35rem 0 0' }}
                  >
                    {t('screenshotSectionHelp')}
                  </p>
                  {ocrError && (
                    <p className="error-text" style={{ margin: 0 }}>
                      {ocrError}
                    </p>
                  )}
                  {ocrWarning && (
                    <p style={{ margin: 0, fontSize: '0.85rem', color: '#b45309' }}>
                      {ocrWarning}
                    </p>
                  )}
                </div>
                <textarea
                  id="customMaterial"
                  className="form-textarea"
                  rows={6}
                  value={customMaterial}
                  onChange={(e) => setCustomMaterial(e.target.value)}
                  placeholder={t('customMaterialPlaceholder')}
                />
              </div>

              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <label className="form-label" htmlFor="customTaskPrompt">
                  {t('customTaskPrompt')}
                </label>
                <div
                  style={{
                    marginBottom: '0.75rem',
                    padding: '0.75rem 0.85rem',
                    borderRadius: '0.75rem',
                    background: '#f9fafb',
                    border: '1px solid #e5e7eb',
                  }}
                >
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '0.75rem',
                      marginBottom: '0.5rem',
                      flexWrap: 'wrap',
                    }}
                  >
                    <span style={{ fontWeight: 600, fontSize: '0.95rem' }}>{t('readyMadePromptsTitle')}</span>
                  </div>
                  <div
                    className={`ready-prompts-grid${language === 'KA' ? ' ready-prompts-grid--ka' : ''}`}
                    style={{
                      display: 'grid',
                      gridTemplateColumns: 'repeat(auto-fill, minmax(17.5rem, 1fr))',
                      gap: '0.5rem',
                    }}
                  >
                    {READY_MADE_PROMPTS.map((readyPrompt) => {
                      const isSelected = selectedReadyPromptId === readyPrompt.id
                      const promptTitle = t(readyPrompt.titleKey)
                      const promptDescription = t(readyPrompt.descriptionKey)
                      return (
                        <button
                          key={readyPrompt.id}
                          type="button"
                          className={`secondary-button ready-prompt-chip${isSelected ? ' is-selected' : ''}${language === 'KA' ? ' ready-prompt-chip--ka' : ''}`}
                          aria-pressed={isSelected}
                          aria-label={`${promptTitle}. ${promptDescription}`}
                          title={promptDescription}
                          onClick={() => handleApplyReadyMadePrompt(readyPrompt.id, readyPrompt.prompt)}
                          style={{
                            display: 'flex',
                            flexDirection: 'column',
                            alignItems: 'stretch',
                            textAlign: 'left',
                            height: '100%',
                            padding: '0.65rem 0.75rem',
                            lineHeight: 1.35,
                          }}
                        >
                          <span style={{ fontWeight: 600, fontSize: '0.9rem' }}>{promptTitle}</span>
                        </button>
                      )
                    })}
                  </div>
                </div>
                <textarea
                  id="customTaskPrompt"
                  className="form-textarea"
                  rows={4}
                  value={customTaskPrompt}
                  onChange={(e) => setCustomTaskPrompt(e.target.value)}
                  placeholder={t('customTaskPromptPlaceholder')}
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="preferredLanguageCustom">
                  {t('preferredLanguageForAdaptation')}
                </label>
                <select
                  id="preferredLanguageCustom"
                  className="form-select"
                  value={preferredLanguage}
                  onChange={(e) => setPreferredLanguage(e.target.value)}
                >
                  <option value="EN">{t('languageEnglish')}</option>
                  <option value="KA">{t('languageGeorgian')}</option>
                </select>
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="customCreativityMode">
                  {t('customCreativityMode')}
                </label>
                <select
                  id="customCreativityMode"
                  className="form-select"
                  value={creativityMode}
                  onChange={(e) => setCreativityMode(e.target.value as 'strict' | 'balanced' | 'creative')}
                >
                  <option value="strict">{t('customCreativityStrict')}</option>
                  <option value="balanced">{t('customCreativityBalanced')}</option>
                  <option value="creative">{t('customCreativityCreative')}</option>
                </select>
                <p style={{ marginTop: '0.35rem', fontSize: '0.82rem', color: '#6b7280' }}>
                  {t('customCreativityHelp')}
                </p>
              </div>

              {customError && (
                <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                  <p className="error-text">{customError}</p>
                </div>
              )}

            {customVerificationReport && (
              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <details>
                  <summary>Verification report</summary>
                  <div
                    style={{
                      border: '1px solid #e5e7eb',
                      borderRadius: '0.75rem',
                      padding: '0.75rem',
                      background: '#fff',
                      whiteSpace: 'pre-wrap',
                      overflowX: 'auto',
                      fontSize: '0.85rem',
                      marginTop: '0.75rem',
                    }}
                  >
                    {JSON.stringify(customVerificationReport, null, 2)}
                  </div>
                </details>
              </div>
            )}

              <div className="form-actions" style={{ gridColumn: '1 / -1' }}>
                <button
                  type="submit"
                  className="primary-button"
                  disabled={customSubmitting}
                >
                  {customSubmitting ? t('generatingWithGemini') : t('runCustomPrompt')}
                </button>
              </div>

              {customResult && (
                <div className="form-field" style={{ gridColumn: '1 / -1', marginTop: '1.25rem' }}>
                  <div className="form-actions" style={{ justifyContent: 'flex-end', marginBottom: '0.5rem' }}>
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={handleDownloadCustomPdf}
                      disabled={downloadingPdf}
                    >
                      {downloadingPdf ? t('downloadingPdf') : t('downloadPdf')}
                    </button>
                  </div>
                  <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '0.75rem', flexWrap: 'wrap' }}>
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={() => void sendFeedback('GOOD')}
                      disabled={feedbackSubmitting}
                    >
                      Good
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={() => void sendFeedback('NEEDS_IMPROVEMENT')}
                      disabled={feedbackSubmitting}
                    >
                      Needs improvement
                    </button>
                  </div>
                  <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap', marginBottom: '0.75rem' }}>
                    {[
                      ['TOO_GENERIC', 'Too generic'],
                      ['WRONG_LANGUAGE', 'Wrong language'],
                      ['MISSED_TASK', 'Missed task'],
                      ['FORMATTING', 'Formatting'],
                      ['OTHER', 'Other'],
                    ].map(([key, label]) => {
                      const typedKey = key as PromptFeedbackReasonTag
                      const selected = negativeReasonTags.includes(typedKey)
                      return (
                        <button
                          key={key}
                          type="button"
                          className="secondary-button"
                          onClick={() => toggleReasonTag(typedKey)}
                          style={{ opacity: selected ? 1 : 0.7, borderWidth: selected ? 2 : 1 }}
                        >
                          {label}
                        </button>
                      )
                    })}
                  </div>
                  {feedbackMessage && (
                    <div style={{ fontSize: '0.85rem', color: '#374151', marginBottom: '0.5rem' }}>
                      {feedbackMessage}
                    </div>
                  )}
                  <div className="form-label">{t('customResult')}</div>
                  <div
                    style={{
                      border: '1px solid #e5e7eb',
                      borderRadius: '0.75rem',
                      padding: '1rem',
                      background: '#fff',
                      whiteSpace: 'pre-wrap',
                    }}
                  >
                    {customResult}
                  </div>
                </div>
              )}
            </form>
          </>
        )}
      </div>
    </div>
  )
}

