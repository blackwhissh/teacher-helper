import { useEffect, useRef, useState } from 'react'
import {
  downloadCustomPromptPdf,
  listStudentProfiles,
  runCustomPrompt,
  type CustomPromptVerificationReport,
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

const DYSLEXIA_ADAPTATION_PROMPT_EN = `Using the teacher-provided text above, create an adapted version for a student with dyslexia.

Requirements:

1. Sentence and language level
   - Rewrite long, compound, or complex sentences as short, simple sentences (one idea per sentence).
   - Avoid embedded clauses and heavy punctuation; prefer straightforward subject–verb–object structure.
   - Prefer high-frequency words and concrete, familiar examples.

2. Amount of information
   - Preserve the core learning ideas and essential facts.
   - Remove or simplify non-essential descriptions, side stories, and complex examples that add cognitive load.
   - If a detail is not necessary for the learning goal, omit it or briefly summarize it.

3. Structure and organization
   - If the text is dense, convert continuous prose into bullet points or short numbered lists.
   - Break the text into short paragraphs (3–5 sentences) with clear paragraph breaks.
   - Where helpful, add short, informative headings for each paragraph or section.

4. Vocabulary and concepts
   - Identify up to 10–15 key or potentially unfamiliar terms.
   - At the beginning, provide a brief, student-friendly glossary:
     - the term,
     - a very short, simple definition,
     - one concrete example sentence using the term in context.

5. Advance organizer and purpose
   - Before the adapted text, add a 2–3 sentence overview that explains:
     - what the text is about,
     - why the student is reading it,
     - what they should pay attention to.

6. Visual and multimodal supports
   - Suggest specific visual supports that could accompany the text (e.g., pictures, diagrams, timelines, story maps, pictograms).
   - Where suitable, recommend providing an audio version of the text or using text-to-speech.

7. Formatting guidelines (for the teacher)
   - Recommend:
     - large font size (around 14–16),
     - line spacing 1.5–2,
     - left-aligned text,
     - relatively short line length,
     - generous white space between sections.

8. Linked tasks and assessment
   - If the text is used for questions, tasks, or tests, avoid adding heavy extra reading.
   - Propose low text-load formats such as:
     - choosing or marking the correct option,
     - matching (word–picture or question–answer),
     - circling or underlining,
     - ordering events in sequence,
     - answering questions based on a picture,
     - filling in missing words with a word bank.

Output (use clear headings or sections):
- the adapted student text;
- the short overview (advance organizer);
- the glossary (up to 10–15 terms, each with a definition and example sentence);
- a concise list of teacher-facing formatting and assessment recommendations.`

const SIMPLIFY_TEXT_PROMPT_EN = `Using the teacher-provided text above, rewrite it so it is accessible for a student with dyslexia.

Output: one continuous adapted version of the text (student-facing), not a lesson plan.

Requirements:
- Use short, clear sentences with one idea per sentence.
- Prefer high-frequency, concrete vocabulary; avoid abstract, idiomatic, or figurative language unless essential to the learning goal.
- Break long paragraphs into shorter ones; use bullet points or short numbered lists when listing information or steps.
- Preserve the main learning ideas and key facts; remove or briefly summarize secondary detail that adds reading load.
- Maintain a neutral, supportive tone that does not talk down to the student.`

const VOCAB_GLOSSARY_PROMPT_EN = `Using the teacher-provided text above, extract up to 10–15 key or potentially unfamiliar terms for a student with dyslexia.

Output: a student-friendly glossary only (no full rewrite of the passage).

Requirements:
- Present entries in a clear table-style layout.
- For each term include: the term; a very short, literal definition (one sentence); one concrete example sentence using the term in a school- or everyday context.
- Order terms from most to least important for understanding this specific text.`

const GUIDED_QUESTIONS_PROMPT_EN = `Using the teacher-provided text above, create 8–10 guided comprehension tasks for a student with dyslexia.

Requirements:
- Keep each prompt short; minimize total reading load in questions and answer choices.
- Prefer these response formats (reuse wording consistently with other items):
  - multiple choice with short options,
  - matching (word–picture or question–answer),
  - ordering events or steps,
  - labeling a simple diagram or picture.
- Include 1–2 items that can be answered mainly with pictures, diagrams, or symbols.
- Avoid long options, dense wording, or tasks that require extended writing.

Output: a numbered list; for each item, state the format (e.g., multiple choice, matching) and any options or word bank if applicable.`

const ALTERNATIVE_ASSESSMENT_PROMPT_EN = `Using the teacher-provided text above, design an assessment for a student with dyslexia that checks the same learning goals as the original material, with minimal reading and writing demand.

Requirements:
- Keep reading and writing load as low as reasonably possible.
- Prefer these formats (aligned with guided practice tasks):
  - multiple choice with short options,
  - matching (word–picture or question–answer),
  - ordering items in the correct sequence,
  - fill-in-the-blank with a visible word bank,
  - picture- or diagram-based questions.
- Where appropriate, allow alternative response modes (oral answer, pointing, selecting, simple manipulatives).
- State success criteria in short, plain language the student can understand.

Output:
- a brief overview of what the assessment measures,
- 6–10 concrete items in low text-load formats,
- short teacher notes on administration and support.`

const STEP_BY_STEP_PROMPT_EN = `Using the teacher-provided text above (for example homework instructions, a project brief, or a worksheet task), break it into a clear, student-facing checklist for a student with dyslexia.

Requirements:
- Produce 8–12 very small numbered steps.
- One clear action per step (e.g., "Read …", "Circle …", "Write …", "Ask the teacher to …"); avoid stacking several instructions in one step.
- Order steps in the sequence the student should follow.
- Where useful, note when to pause, check work, or ask for help.

Output: a printable checklist the student can follow directly.`

const GRAPHIC_ORGANIZERS_PROMPT_EN = `Using the teacher-provided text above, design 2–3 visual or graphic organizers for a student with dyslexia (e.g., story map, cause-and-effect chart, sequence timeline, comparison chart).

For each organizer, provide for the teacher:
- layout (boxes, arrows, columns, rows, timeline, etc.),
- labels or headings for each part,
- what information from this specific text belongs in each part,
- one short, concrete example of a filled-in entry.

Requirements:
- Each organizer should reduce reading load and make relationships between ideas visible.`

const READING_GUIDE_PROMPT_EN = `Using the teacher-provided text above, create a short, structured reading guide for a student with dyslexia.

Include:
- a 3–4 sentence overview: what the text is about, why the student is reading it, and what to focus on;
- 3–5 "before reading" prompts: activate prior knowledge, set purpose, or preview key ideas (minimal reading load);
- 3–5 "while reading" prompts: short, concrete cues for what to notice, underline, or annotate;
- 3–5 "after reading" prompts or tasks: check understanding with low writing demand (e.g., choose, match, draw, or give a brief oral or written answer).

Output: teacher-facing language suitable to read aloud or simplify further for the student.`

const MULTISENSORY_ACTIVITIES_PROMPT_EN = `Using the teacher-provided text above, propose 5–7 multisensory follow-up activities that help a student with dyslexia understand and remember the content.

Include a mix such as:
- oral retelling (e.g., using pictures or key word cards),
- acting out or brief role-play of important events or concepts,
- drawing, sequencing images, or simple models,
- manipulatives or objects to represent main ideas,
- short games that check understanding without long reading or writing (e.g., sorting, matching).

For each activity, provide:
- learning goal,
- materials (realistic for a typical classroom),
- teacher instructions in 3–5 short steps.`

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

const PARENT_NOTE_PROMPT_EN = `Using the teacher-provided text above as context, write a short, teacher-facing note that can be sent to parents about an adapted reading or learning task for their child with dyslexia.

Requirements:
- Warm, respectful, supportive tone; plain language, no jargon.
- 2–3 sentences on the goal of the adaptation (what the child is practicing and why it supports dyslexia-friendly learning).
- 2–3 practical home suggestions (e.g., reading aloud together, audio or text-to-speech, talking through pictures, praising effort).

Output: note text only, ready to send or lightly personalize.`

const READY_MADE_PROMPTS = [
  { id: 'dyslexiaAdaptation', prompt: DYSLEXIA_ADAPTATION_PROMPT_EN, titleKey: 'promptDyslexiaAdaptationTitle' },
  { id: 'simplifyText', prompt: SIMPLIFY_TEXT_PROMPT_EN, titleKey: 'promptSimplifyTextTitle' },
  { id: 'vocabularyGlossary', prompt: VOCAB_GLOSSARY_PROMPT_EN, titleKey: 'promptVocabularyGlossaryTitle' },
  { id: 'guidedQuestions', prompt: GUIDED_QUESTIONS_PROMPT_EN, titleKey: 'promptGuidedQuestionsTitle' },
  { id: 'alternativeAssessment', prompt: ALTERNATIVE_ASSESSMENT_PROMPT_EN, titleKey: 'promptAlternativeAssessmentTitle' },
  { id: 'stepByStep', prompt: STEP_BY_STEP_PROMPT_EN, titleKey: 'promptStepByStepTitle' },
  { id: 'graphicOrganizers', prompt: GRAPHIC_ORGANIZERS_PROMPT_EN, titleKey: 'promptGraphicOrganizersTitle' },
  { id: 'readingGuide', prompt: READING_GUIDE_PROMPT_EN, titleKey: 'promptReadingGuideTitle' },
  { id: 'multisensoryActivities', prompt: MULTISENSORY_ACTIVITIES_PROMPT_EN, titleKey: 'promptMultisensoryActivitiesTitle' },
  { id: 'parentNote', prompt: PARENT_NOTE_PROMPT_EN, titleKey: 'promptParentNoteTitle' },
] as const

export function CustomPromptsPage() {
  const { t } = useLanguage()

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
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.5rem' }}>
                    {READY_MADE_PROMPTS.map((readyPrompt) => {
                      const isSelected = selectedReadyPromptId === readyPrompt.id
                      return (
                        <button
                          key={readyPrompt.id}
                          type="button"
                          className={`secondary-button ready-prompt-chip${isSelected ? ' is-selected' : ''}`}
                          aria-pressed={isSelected}
                          onClick={() => handleApplyReadyMadePrompt(readyPrompt.id, readyPrompt.prompt)}
                        >
                          {t(readyPrompt.titleKey)}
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

