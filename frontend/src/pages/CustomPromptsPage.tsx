import { useEffect, useState } from 'react'
import {
  downloadCustomPromptPdf,
  listStudentProfiles,
  runCustomPrompt,
  type CustomPromptVerificationReport,
  type StudentProfile,
} from '../api'
import { useLanguage } from '../LanguageContext'
import '../components/Layout.css'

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

const DYSLEXIA_ADAPTATION_PROMPT_EN = `Using the teacher-provided text above, create an adapted version specifically for a student with dyslexia.

Follow these requirements closely:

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
     - choosing the correct option (✔️),
     - matching (word–picture or question–answer),
     - circling or underlining,
     - ordering events in sequence,
     - answering questions based on a picture,
     - filling in missing words with a word bank.

Produce:
- the adapted student text;
- the short overview;
- the glossary;
- a concise list of teacher-facing formatting and assessment recommendations.`

const SIMPLIFY_TEXT_PROMPT_EN = `Using the teacher-provided text above, rewrite it so it is accessible for a student with dyslexia.

Produce one continuous adapted version of the text and follow these rules:
- Use short, clear sentences with one idea per sentence.
- Prefer high-frequency, concrete vocabulary and avoid abstract, idiomatic, or figurative language where possible.
- Break long paragraphs into shorter ones and use bullet points or numbered lists when listing information or steps.
- Keep the main learning ideas and key facts; remove or briefly summarize secondary details and complex side explanations.
- Maintain a neutral, supportive tone that does not talk down to the student.`

const VOCAB_GLOSSARY_PROMPT_EN = `From the text above, extract up to 15 key terms that might be challenging for a student with dyslexia.

Create a student-friendly vocabulary support section with a clear table-style structure. For each term, provide:
- the term,
- a very short, simple definition (one sentence, literal and concrete),
- one concrete example sentence that uses the term in context from school or daily life.

Order the terms from most important to least important for understanding this specific text.`

const GUIDED_QUESTIONS_PROMPT_EN = `Using the text above, create 8–10 guided comprehension tasks designed for a student with dyslexia.

Follow these rules:
- Use short, clear questions with minimal reading demand.
- Prefer formats such as:
  - multiple choice,
  - matching (word–picture or question–answer),
  - ordering events or steps,
  - labeling a simple diagram or picture.
- Include 1–2 tasks that can be answered mainly through pictures, diagrams, or symbols.
- Avoid long answer options, complex wording, or tasks that require long written responses.

Present the questions in a numbered list, clearly indicating the response format for each item.`

const ALTERNATIVE_ASSESSMENT_PROMPT_EN = `Design an assessment for the content above that is accessible to a student with dyslexia while still checking the same learning goals.

Follow these principles:
- Keep reading and writing load as low as reasonably possible.
- Use formats such as:
  - multiple choice with short options,
  - matching (word–picture or question–answer),
  - ordering items in the correct sequence,
  - fill-in-the-blank items with a clear word bank,
  - picture-based or diagram-based questions.
- Allow alternative response modes where appropriate (oral explanation, pointing, selecting, using manipulatives).
- Make success criteria explicit and easy to understand for the student.

Provide:
- a short overview of the assessment purpose,
- 6–10 concrete assessment items in low text-load formats,
- brief teacher notes on how to administer and support the student.`

const STEP_BY_STEP_PROMPT_EN = `Take the assignment description above and break it into a clear, student-facing checklist for a student with dyslexia.

Produce 8–12 very small, numbered steps and follow these rules:
- Use one clear action per step (e.g., "Read...", "Circle...", "Write...", "Ask the teacher to...").
- Use simple, concrete language and avoid multiple instructions in one sentence.
- Arrange the steps in the exact order the student should follow them.
- Where useful, mention when the student should pause, check their work, or ask for help.

Write the final output so it can be printed and used directly as a checklist by the student.`

const GRAPHIC_ORGANIZERS_PROMPT_EN = `Using the text above, design 2–3 visual or graphic organizers that support a student with dyslexia (for example: story map, cause-and-effect chart, sequence timeline, comparison chart).

For each organizer, describe clearly for the teacher:
- the layout (e.g., boxes, arrows, columns, rows, timeline),
- the labels or headings for each part,
- what type of information from this specific text goes into each part,
- one short, concrete example of how the organizer would be filled in.

Make sure each organizer reduces reading load and helps the student see relationships between ideas.`

const READING_GUIDE_PROMPT_EN = `Create a short, structured reading guide for a student with dyslexia for the text above.

Include:
- a 3–4 sentence overview explaining what the text is about and why the student is reading it;
- 3–5 "before reading" prompts that activate prior knowledge, set a purpose, or preview key ideas (minimal reading load);
- 3–5 "while reading" prompts that tell the student what to look for, underline, or annotate (short, concrete instructions);
- 3–5 "after reading" prompts or tasks that check understanding with low writing demand (e.g., choose, match, draw, or briefly explain).

Write the guide in teacher-facing language so it can be read aloud or simplified further for the student if needed.`

const MULTISENSORY_ACTIVITIES_PROMPT_EN = `Based on the text above, propose 5–7 multi-sensory follow-up activities that help a student with dyslexia understand and remember the content.

Include a range of activities such as:
- oral retellings (e.g., tell the story using pictures or key words),
- acting out or role-play of key events or concepts,
- drawing, sequencing pictures, or building simple models,
- using manipulatives or objects to represent main ideas,
- simple games that check understanding without long reading or writing (e.g., card sorting, matching, board games).

For each activity, describe:
- the goal,
- the materials needed (keep them realistic for a classroom),
- clear teacher instructions in 3–5 short steps.`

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

const PARENT_NOTE_PROMPT_EN = `Write a short, teacher-facing note that can be sent to parents explaining an adapted reading task for their child with dyslexia, based on the text above.

Use:
- a warm, respectful, and supportive tone;
- clear, simple language that avoids technical jargon;
- 2–3 sentences describing the goal of the adapted task (what it helps the child practice and why it is helpful for dyslexia);
- 2–3 practical, realistic suggestions for how parents can support their child at home (for example, reading aloud together, using audio, discussing pictures, or praising effort).`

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

  const [screenshotFile, setScreenshotFile] = useState<File | null>(null)
  const [ocrRunning, setOcrRunning] = useState(false)
  const [ocrError, setOcrError] = useState<string | null>(null)

  const handleApplyReadyMadePrompt = (content: string) => {
    setCustomTaskPrompt((prev) => {
      const trimmed = prev.trim()
      if (!trimmed) return content
      return `${trimmed}\n\n${content}`
    })
  }

  const handleScreenshotChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0] ?? null
    setScreenshotFile(file)
    setOcrError(null)
  }

  const handleExtractTextFromScreenshot = async () => {
    if (!screenshotFile) {
      setOcrError(t('screenshotRequired'))
      return
    }

    console.log('[OCR] Starting OCR for screenshot', {
      name: screenshotFile.name,
      size: screenshotFile.size,
      type: screenshotFile.type,
    })

    setOcrRunning(true)
    setOcrError(null)
    try {
      const worker = await getOcrWorker()

      console.log('[OCR] Worker ready, starting recognize()')

      const {
        data: { text },
      } = await worker.recognize(
        screenshotFile,
        {},
        {
          // Allow Latin (for English) + Georgian mkhedruli letters and common punctuation.
          // Force a single uniform block of text with a reasonable DPI hint.
          tessedit_char_whitelist:
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 აბგდევზთიკლმნოპჟრსტუფქღყშჩცძწჭხჯჰ.,;:!?\"'()[]{}-–—«»",
          tessedit_pageseg_mode: '6',
          user_defined_dpi: '300',
        }
      )

      console.log('[OCR] recognize() completed')

      const cleaned = text?.trim() ?? ''
      if (!cleaned) {
        console.log('[OCR] No text found in image')
        setOcrError(t('screenshotNoTextFound'))
        return
      }

      console.log('[OCR] Text extracted, updating customMaterial')

      setCustomMaterial((prev) => {
        const existing = prev.trim()
        if (!existing) return cleaned
        return `${existing}\n\n${cleaned}`
      })
    } catch (err) {
      console.error('[OCR] Error during OCR', err)
      setOcrError(t('screenshotOcrFailed'))
    } finally {
      console.log('[OCR] Finished OCR flow')
      setOcrRunning(false)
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
    if (!customStudentId) {
      console.warn('[CustomPrompt][Generate] Validation failed: missing student profile')
      setCustomError(t('customStudentRequired'))
      console.groupEnd()
      return
    }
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
      const requestPayload = {
        studentProfileId: customStudentId,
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
    if (!customStudentId || !customResult?.trim()) {
      return
    }
    setDownloadingPdf(true)
    try {
      const pdfBlob = await downloadCustomPromptPdf({
        studentProfileId: customStudentId,
        preferredLanguage,
        taskPrompt: customTaskPrompt,
        generatedContent: customResult,
      })
      const url = window.URL.createObjectURL(pdfBlob)
      const link = document.createElement('a')
      link.href = url
      link.download = `custom-prompt-${customStudentId}.pdf`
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
                {profiles.length === 0 ? (
                  <p className="empty-state">{t('noProfiles')}</p>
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
                    style={{
                      display: 'flex',
                      flexWrap: 'wrap',
                      gap: '0.5rem',
                      alignItems: 'center',
                    }}
                  >
                    <input
                      type="file"
                      accept="image/*"
                      onChange={handleScreenshotChange}
                    />
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={handleExtractTextFromScreenshot}
                      disabled={ocrRunning || !screenshotFile}
                    >
                      {ocrRunning ? t('screenshotExtracting') : t('screenshotExtractButton')}
                    </button>
                  </div>
                  <p style={{ fontSize: '0.8rem', color: '#6b7280' }}>
                    {t('screenshotSectionHelp')}
                  </p>
                  {ocrError && (
                    <p className="error-text" style={{ margin: 0 }}>
                      {ocrError}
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
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(DYSLEXIA_ADAPTATION_PROMPT_EN)}
                    >
                      {t('promptDyslexiaAdaptationTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(SIMPLIFY_TEXT_PROMPT_EN)}
                    >
                      {t('promptSimplifyTextTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(VOCAB_GLOSSARY_PROMPT_EN)}
                    >
                      {t('promptVocabularyGlossaryTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(GUIDED_QUESTIONS_PROMPT_EN)}
                    >
                      {t('promptGuidedQuestionsTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(ALTERNATIVE_ASSESSMENT_PROMPT_EN)}
                    >
                      {t('promptAlternativeAssessmentTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(STEP_BY_STEP_PROMPT_EN)}
                    >
                      {t('promptStepByStepTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(GRAPHIC_ORGANIZERS_PROMPT_EN)}
                    >
                      {t('promptGraphicOrganizersTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(READING_GUIDE_PROMPT_EN)}
                    >
                      {t('promptReadingGuideTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(MULTISENSORY_ACTIVITIES_PROMPT_EN)}
                    >
                      {t('promptMultisensoryActivitiesTitle')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      style={{
                        paddingInline: '0.9rem',
                        paddingBlock: '0.35rem',
                        fontSize: '0.85rem',
                        borderRadius: '999px',
                      }}
                      onClick={() => handleApplyReadyMadePrompt(PARENT_NOTE_PROMPT_EN)}
                    >
                      {t('promptParentNoteTitle')}
                    </button>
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
                  disabled={customSubmitting || profiles.length === 0}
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

