import { useEffect, useState } from 'react'
import { downloadCustomPromptPdf, listStudentProfiles, runCustomPrompt, type StudentProfile } from '../api'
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

const DYSLEXIA_ADAPTATION_PROMPT_EN = `Adapt the following text for a student with dyslexia, applying these principles:

1. Rewrite complex compound and complex sentences as simple sentences.
2. Avoid embedded clauses inside long sentences. Instead, separate them into short, standalone sentences.
3. Reduce the amount of information while preserving the main idea – remove unnecessary descriptions, secondary details, or hard-to-understand examples.
4. If the text is dense with details, change its structure: for example, turn continuous prose into bullet points or numbered lists so that the student can process it more easily.
5. Identify unfamiliar or new words and terms that appear in the text and provide a short, simple glossary with definitions at the beginning.
6. Add a very brief introductory overview before the text that explains what the text is about and what the student is going to read.
7. Break the text into clear paragraphs. Optionally, give each paragraph a short heading.
8. Highlight important details in bold, such as titles, names, and place names.
9. Where appropriate, suggest visual supports that could accompany the text (illustrations, event diagrams, pictograms, schemas).
10. Consider offering an audio version of the text to support comprehension.
11. Apply these formatting guidelines:
   - Use a large font size (14–16).
   - Line spacing 1.5–2.
   - Left-align the text.
   - Use short lines.
   - Leave plenty of white space on the page.
12. When modifying tests or tasks connected to the text, avoid overloading the student with additional reading (for example, “what did you read and what did you understand?” questions). Focus on checking knowledge. Prefer simple structures such as:
   - Selecting the correct answer (✔️).
   - Matching (word–picture / question–answer).
   - Circling.
   - Ordering items in the correct sequence.
   - Answering based on a picture.
   - Filling in missing words to check understanding of meaning.

Use these instructions to adapt the material below for a student with dyslexia.`

const SIMPLIFY_TEXT_PROMPT_EN = `Rewrite the following text for a student with dyslexia.

- Use short, simple sentences.
- Prefer high-frequency words and concrete examples.
- Break long paragraphs into smaller ones and use bullet points where helpful.
- Keep the main ideas and remove unnecessary descriptions or secondary details.`

const VOCAB_GLOSSARY_PROMPT_EN = `From the text below, extract up to 15 key terms that might be difficult for a student with dyslexia.

Create a student-friendly glossary. For each term, provide:
- the term,
- a very short, simple definition,
- one concrete example sentence that uses the term in context.`

const GUIDED_QUESTIONS_PROMPT_EN = `Based on the text below, create 8–10 comprehension questions for a student with dyslexia.

- Use short, clear questions.
- Prefer multiple-choice and matching items.
- Include 1–2 picture-based or “label the diagram” tasks.
- Avoid long answer options and heavy reading load.`

const ALTERNATIVE_ASSESSMENT_PROMPT_EN = `Design an assessment for the following content suitable for a student with dyslexia.

Prefer formats such as:
- multiple choice,
- matching (word–picture or question–answer),
- ordering items in the correct sequence,
- fill-in-the-blank with a word bank,
- picture-based questions.

Avoid long reading passages and long written responses.`

const STEP_BY_STEP_PROMPT_EN = `Take the assignment description below and break it into 8–12 very small, numbered steps for a student with dyslexia.

- Use one clear action per step.
- Use simple language.
- Write the steps so they can be used as a checklist for the student.`

const GRAPHIC_ORGANIZERS_PROMPT_EN = `From the text below, design 2–3 graphic organizers for a student with dyslexia (for example: story map, cause-and-effect chart, timeline).

For each organizer, describe:
- the layout (boxes, arrows, sequence),
- the labels for each part,
- one example of how the text content would be filled in.`

const READING_GUIDE_PROMPT_EN = `Create a short reading guide for a student with dyslexia for the text below.

Include:
- a one-paragraph overview of what the text is about,
- 3–5 “before reading” questions or prompts,
- 3–5 “while reading” prompts (what to underline, what to notice),
- 3–5 “after reading” reflection prompts with minimal writing demand.`

const MULTISENSORY_ACTIVITIES_PROMPT_EN = `Based on the text below, propose 5–7 multi-sensory activities for a student with dyslexia.

Include activities such as:
- oral retellings,
- acting out or role-play,
- drawing or sequencing pictures,
- using manipulatives or objects,
- simple games that check understanding without long reading or writing.`

const PARENT_NOTE_PROMPT_EN = `Write a short note to parents explaining an adapted reading task for their child with dyslexia, based on the text below.

Use:
- warm, supportive tone,
- simple language,
- 1–2 sentences about the goal of the task,
- 1–2 practical suggestions for how parents can support their child at home.`

export function CustomPromptsPage() {
  const { t } = useLanguage()

  const [profiles, setProfiles] = useState<StudentProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const [preferredLanguage, setPreferredLanguage] = useState('EN')
  const [customStudentId, setCustomStudentId] = useState<number | null>(null)
  const [customMaterial, setCustomMaterial] = useState('')
  const [customTaskPrompt, setCustomTaskPrompt] = useState('')
  const [customResult, setCustomResult] = useState<string | null>(null)
  const [customSubmitting, setCustomSubmitting] = useState(false)
  const [downloadingPdf, setDownloadingPdf] = useState(false)
  const [customError, setCustomError] = useState<string | null>(null)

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

  const handleCustomSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!customStudentId) {
      setCustomError(t('customStudentRequired'))
      return
    }
    if (!customMaterial.trim()) {
      setCustomError(t('customMaterialRequired'))
      return
    }
    if (!customTaskPrompt.trim()) {
      setCustomError(t('customTaskPromptRequired'))
      return
    }
    setCustomError(null)
    setCustomSubmitting(true)
    try {
      const result = await runCustomPrompt({
        studentProfileId: customStudentId,
        preferredLanguage,
        material: customMaterial,
        taskPrompt: customTaskPrompt,
      })
      if (result.errorMessage) {
        setCustomError(result.errorMessage)
      }
      setCustomResult(result.generatedContent ?? '')
    } catch (err) {
      console.error(err)
      setCustomError(t('couldNotGenerate'))
    } finally {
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

              {customError && (
                <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                  <p className="error-text">{customError}</p>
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

