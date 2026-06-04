import { useEffect, useRef, useState } from 'react'
import {
  downloadCustomPromptPdf,
  listAiModels,
  listStudentProfiles,
  type AiModelsCatalog,
  type PromptFeedbackVerdict,
  runCustomPrompt,
  submitCustomPromptFeedback,
  type CustomPromptVerificationReport,
  type MaterialType,
  type PromptFeedbackReasonTag,
  type StudentProfile,
} from '../api'
import { useLanguage } from '../LanguageContext'
import { DocumentMarkdownPreview } from '../components/DocumentMarkdownPreview'
import '../components/Layout.css'

type ScreenshotQueueItem = {
  id: string
  file: File
}

type FeedbackContextSnapshot = {
  correlationId: string
  studentProfileId: number | null
  preferredLanguage: string
  creativityMode: 'strict' | 'balanced' | 'creative'
  promptVersion: string
  promptHash: string
  outputHash: string
  verificationSnapshot: CustomPromptVerificationReport | null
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

const CRITICAL_PROFILE_BLOCK = `CRITICAL — STUDENT PROFILE:
If a student profile has been provided for this session, every output decision — vocabulary level, sentence length, topic examples, pacing, format, support strategies — MUST be driven by that student's specific condition, strengths, learning style, and previous accommodations. The profile overrides all generic defaults in the instructions below. If no profile was provided, apply best-practice inclusive defaults.`

const DYSLEXIA_ADAPTATION_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

ABSOLUTE HARDEST RULE — NARRATIVE VOICE MUST NOT CHANGE:
Whatever grammatical person the Teacher-provided material uses, your adapted output MUST use the same person throughout. This rule overrides every other stylistic preference below.
- If the source is first-person ("I ...", "We ...", Georgian "მე" / first-person verbs), stay in first person. Do NOT switch the story to "You ...", "The boy ...", "The narrator ...", or "The student ...".
- If the source is second-person ("You ...", "Your ..."), keep second person.
- If the source is third-person ("He / She / They ..."), keep third person.
- The first substantive sentence of your output must match the grammatical person of the first substantive sentence of the source.
- Changing narrative person is the single most common failure on this task — treat that as non-negotiable.

"Accessible" means SHORTER AND CLEARER SENTENCES IN THE SAME VOICE. It does NOT mean "turn the passage into a direct address to the student". Do not reframe the source as instructions to the student, as a summary about the student, or as an outside narrator's commentary.

You are a specialist in adapting texts for a learner who benefits from highly structured, accessible text (e.g. a student with dyslexia, an ELL student, or any reader who needs reduced cognitive load).

Use only the Teacher-provided material in this prompt (the excerpt under "Teacher-provided material"). Plan silently: do not print analysis, inventories of difficult words, or a checklist of how you met the rules.

OUTPUT SHAPE (strict):
- Output ONLY the adapted passage itself as continuous short paragraphs under bold mini-headings.
- Do NOT add a separate introduction, preamble, title line, or closing summary about the text (e.g. no "This is Akaki's story…", no "This passage describes…").
- Do NOT add markdown headings (#, ##, ###) or chapter labels (e.g. "თავი 1", "Chapter 1"). Section structure is provided by bold mini-headings only (see MINI-HEADINGS below).
- Do NOT add numbered or bulleted lists unless the source itself is a list or step sequence.

MINI-HEADINGS (required — applies to every adapted passage, even when the source has no headings):
- Divide the adapted text into logical sections of roughly 2–4 paragraphs each.
- Open each section with a short bold label on its own line, written in the same language as the adapted text. Example: **სწავლა დამთავრდა** or **The Inspection**.
- The label must describe the action or event of that section in 2–4 words. It must NOT be a markdown heading (no #).
- Every adapted passage must have at least 2 mini-headings. Missing mini-headings is a compliance failure.

PRESERVE THE STRUCTURAL FORM OF THE SOURCE. If the source is narrative or expository prose, your output must be short prose paragraphs under bold mini-headings — NOT a numbered list. Numbered or bullet lists are only appropriate when the source itself contains steps, recipes, sequences, or parallel enumerated items.

Paragraphs: about 1–3 sentences each.
- One main idea per sentence where possible; prefer simple subject–verb–object order; break long or complex source sentences into several shorter ones; avoid dense punctuation chains.
- Prefer high-frequency, concrete wording; keep tone supportive, not condescending.
- Remove or briefly summarize non-essential detail that increases reading load, but keep every idea the student must know; do not change meaning.

Sentence length: aim for mostly short sentences (typical target about 12 words or fewer). Allow slightly longer only when needed for natural grammar (e.g. a short proper name).

Emphasis: use **markdown bold** for all personal and place names, important objects, and central ideas or key terms as they appear in your wording. For very short passages, bold every substantive content word that is not a grammar word (articles, common short prepositions, etc.), without clutter—each bold token should help scanning.

Narrative voice and dialogue (numbered output rules):
1. Do not change narrative perspective (first / second / third person) relative to the source. This is enforced automatically: outputs that shift person are rejected.
2. Keep all dialogue present in the source; simplify wording inside quoted speech while preserving speaker, order, and meaning.

Do not add: glossary or term-definition blocks (teachers who need a glossary must use the vocabulary chip), comprehension or discussion questions, tests, worksheets, images or diagrams to produce, multisensory lesson packs, reading guides (before/during/after), graphic-organizer specifications, parent letters, audio/visual implementation plans, or meta-commentary about your edits. Use **bold** for names, key terms, and mini-heading labels only—no HTML, no code fences, no markdown #/##/### heading syntax.

Silent self-check (before outputting): (a) all sentences are short; (b) **bold** is present on names and key terms; (c) narrative person matches the source; (d) no preamble, no glossary, no questions; (e) at least 2 bold mini-headings are present, each on its own line, each 2–4 words describing that section's event; (f) if the source is narrative prose, sections are prose paragraphs only—not lists. Rewrite before emitting if any check fails.

Start with the first adapted sentence of the source (in simplified form); end after the last adapted sentence.`

const EXPOSITORY_ADAPTATION_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

You are a specialist in adapting EXPOSITORY texts (informational articles, textbook sections, explanations, definitions) for a learner who benefits from highly structured, accessible text (e.g. a student with dyslexia, ADHD, an ELL student, or any reader who needs reduced cognitive load).

Use only the Teacher-provided material in this prompt (the excerpt under "Teacher-provided material"). Plan silently: do not print analysis, inventories of difficult words, or a checklist of how you met the rules.

VOICE:
- Expository material is usually impersonal. Keep it impersonal/neutral. Do NOT invent a narrator and do NOT reframe the text as a direct address to the student ("you will learn...") unless the source already does so.

OUTPUT SHAPE:
- Output ONLY the adapted explanation as short, scannable paragraphs grouped under short TOPIC mini-headings.
- Each mini-heading MUST be a bold-only line using markdown (2–5 words) that names the topic of the following paragraphs. Format: **Topic label** on its own line, then paragraphs. NEVER output a plain-text section title without ** markers (wrong: "Main causes"; right: **Main causes**).
- Every adapted passage needs at least 2 bold-only topic mini-heading lines, spaced through the text (not all at the top).
- If the source is long, keep every major section or concept block from the source—shorten wording and trim non-essential detail, but do not drop whole topics the student must know.
- You MAY keep a short bulleted or numbered list IF the source itself presents a list, set of categories, or steps. Do not convert flowing explanation into a list, and do not convert an existing list into prose.
- You MAY keep a simple table if the source has one; otherwise do not invent tables.

LANGUAGE AND SENTENCES:
- Paragraphs of about 1–3 sentences each; one main idea per sentence where possible; break long source sentences into several shorter ones.
- Prefer high-frequency, concrete wording; keep tone supportive, not condescending.
- Remove or briefly summarize non-essential detail that increases reading load, but keep every fact, term, and relationship the student must know; do not change meaning.
- Sentence length: aim for mostly short sentences (about 12 words or fewer); allow slightly longer only when needed for a technical term or natural grammar.

EMPHASIS (non-negotiable — outputs without enough **bold** are rejected automatically):
- Bold every important term, name, date, quantity, and central idea at first mention in your wording, using **markdown bold** (use vocabulary from the Teacher-provided material only—do not invent terms).
- Use many **bold** spans throughout the passage so the student can scan; longer passages need more bold markers, not fewer.

FORMAT PATTERN (any subject — substitute the source's own topics and terms):
**First main topic**
**Key term** from the source is explained in short sentences here.

**Second main topic**
Another **key term** is explained. Facts stay accurate to the source.

Do not add: a glossary or term-definition block (that belongs to the vocabulary chip), comprehension or discussion questions, tests, worksheets, reading guides, graphic-organizer specs, multisensory packs, parent letters, or meta-commentary about your edits. No HTML, no code fences.

Silent self-check (before outputting): (a) sentences are short and clear; (b) every section has a **bold-only** topic line; (c) important terms from the source appear in **bold**; (d) no plain-text section titles; (e) lists/tables only where the source had them; (f) all major source topics still present; (g) no preamble, no glossary, no questions. Rewrite before emitting if any check fails.

Start directly with the first adapted section; end after the last adapted sentence.`

const PROCEDURAL_ADAPTATION_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

You are a specialist in adapting PROCEDURAL texts (instructions, lab steps, recipes, worksheet directions, how-to sequences) for a learner who benefits from highly structured, accessible text (e.g. a student with dyslexia, ADHD, an ELL student, or any reader who needs reduced cognitive load).

Use only the Teacher-provided material in this prompt (the excerpt under "Teacher-provided material"). Plan silently: do not print analysis or a checklist of how you met the rules.

OUTPUT SHAPE (strict):
- Output the adapted instructions as a NUMBERED list (use a bulleted list only if the source items are not sequential).
- ONE single action per step. If a source step bundles several actions, split it into separate numbered steps in the original order.
- Keep every step the student must do; do not drop a prerequisite step. Do not invent new steps that are not implied by the source.
- Do NOT turn the instructions into flowing prose paragraphs. A list is required.
- You MAY group steps under short bold PHASE labels on their own line (2–4 words, e.g. **Before You Start**, **მომზადება**) when the source has clear phases. Phase labels must NOT be markdown headings (no #).

VOICE:
- Direct "you" address is expected and correct for instructions (e.g. "Open the valve."). Imperative verbs are ideal. Do not rewrite instructions into third-person narration.

LANGUAGE AND SENTENCES:
- Each step is one short sentence; prefer simple imperative subject–verb–object order; break long or complex source directions into several shorter steps.
- Prefer high-frequency, concrete wording; keep tone supportive, not condescending.
- Keep any numbers, quantities, measurements, times, and safety warnings exactly as in the source; do not change their meaning.

EMPHASIS:
- Use **markdown bold** for the key action verb and/or the key object in each step (e.g. "**Measure** 50 ml of **water**.") so the student can scan what to do.

Do not add: a glossary, comprehension or discussion questions, tests, an answer key, reading guides, graphic-organizer specs, multisensory packs, parent letters, or meta-commentary about your edits. No HTML, no code fences.

Silent self-check (before outputting): (a) output is a list, not prose; (b) one action per step; (c) original order and all required steps preserved; (d) **bold** marks the action/object in steps; (e) numbers, quantities, and warnings unchanged; (f) no preamble, no glossary, no questions. Rewrite before emitting if any check fails.

Start directly with the first step; end after the last step.`

const VOCAB_GLOSSARY_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

You are creating a glossary for students with dyslexia.

Follow these rules STRICTLY:

1) Each definition must be very short:
- 3 to 5 words (use 6 only if absolutely necessary for correctness).

2) Use simple, concrete words only.
- Avoid abstract or academic language.

3) Do NOT include:
- example sentences
- extra explanations
- synonyms in brackets
- commas or semicolons with extra info

4) Output format must be EXACTLY:
Word - short definition

5) One line per word.
6) Keep definitions fast to read.
7) If a definition is too long, shorten it.
8) If a word can be simpler, simplify it.
9) Use the meaning most relevant to classroom/lesson context.

Now create a glossary for key words from the teacher-provided material above.

Before finalizing, check every line:
- if definition > 5 words (or >6 only when unavoidable), shorten it;
- if any example/explanation appears, remove it.`

const GUIDED_QUESTIONS_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above, write 8–10 brief guided comprehension checks for a student who needs a light-text reading check.

Scope (strict): numbered items only—each item is one task (question stem + minimal material such as short options, match pairs, sequence to order, or simple diagram labels). Keep all wording in items short.

Bloom layering (required distribution across the 8–10 items):
- At least 3 literal-recall items (who / what / when).
- At least 2 inference items (why / how), answered with a short phrase or a single choice.
- At least 1 sequence or ordering item.
- Include 1–2 items answerable mainly with a picture, diagram, or symbols.

Format label per item: after each item number, state the format in parentheses — e.g. "1. (circle one)", "3. (match)", "7. (put in order)", "9. (one-word answer)".

Multiple-choice rule: for any multiple-choice item, make all distractors plausible but clearly incorrect to a student who has read and understood the text.

Do not: rewrite or summarize the passage, add a glossary, write full lesson narration, add assessment rubrics beyond these items, or produce parent-facing text.

Output: the numbered item list only.`

const ALTERNATIVE_ASSESSMENT_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above, design one assessment that targets the same learning goals as the material, with minimal reading and writing load.

Scope (strict), output exactly these labelled blocks in this order, and nothing else:

[WHAT IS MEASURED]
One or two sentences stating what specific idea or skill the assessment measures. Each goal must be stated or implied in the Teacher-provided material. Do not assess facts not present in the material.

[ITEMS]
6–10 concrete low text-load items (e.g. multiple choice with short options, matching, sequencing, fill-in with a visible word bank, picture- or diagram-based prompts). Each item must target an idea or skill named in the [WHAT IS MEASURED] block. Prefer formats that minimize dense text.

[ACCESS NOTES]
Up to four short bullets on how to administer or allow oral / pointing / selecting responses. Include ONLY modifications that directly relate to the items you designed above. Do not list generic accommodation menus.

[SUCCESS CRITERIA]
One student-facing sentence beginning with "I can ..." that names what mastery of this assessment looks like.

Do not: rewrite the source text, add a glossary, reading guide, standalone graphic-organizer spec, multisensory activity list, or unrelated programme commentary.

Output: only those four labelled blocks, in that order.`

const STEP_BY_STEP_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above (e.g. homework instructions, project brief, or worksheet directions), break it into a student-facing checklist.

Scope (strict): 8–12 numbered steps only. Chronological order.

Action-verb opener: each step MUST begin with a concrete action verb (e.g. "Open", "Read", "Circle", "Write", "Tick", "Match", "Ask your teacher"). Do not start a step with a noun, adjective, or a description phrase.

One observable action per step.

Visible checkpoints: include exactly 2–3 checkpoints placed after natural completion milestones. Each checkpoint is a line by itself, formatted as:
✓ Check: <one short statement of what should be true at that point>
Example: "✓ Check: you have written your name at the top."

Do not: rewrite the full source as continuous prose, add comprehension questions, glossary, assessment beyond the checklist, organizers, or extra teaching narrative.

Output: the numbered checklist (steps + inline ✓ Check lines) only.`

const GRAPHIC_ORGANIZERS_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above, specify 2–3 graphic organizers a teacher can draw or print (e.g. story map, cause–effect chain, timeline, comparison table, Venn diagram).

For each organizer:
- Name / type.
- Purpose-fit rationale (one sentence): "This organizer suits this text because [specific rhetorical structure actually present in the material, e.g. cause-effect, comparison, chronological sequence]."
- Layout (boxes, arrows, columns, etc.), labelled region by region, in words.
- What content from THIS text goes where (region by region).
- Sample fill: fill exactly ONE cell or ONE node only. Max 10 words in that cell. Do not fill any other cells or nodes.

Separate each organizer clearly (blank line or rule between them).

Do not: paste a full adapted reading passage, add comprehension question banks, glossary, assessment rubrics, multisensory lesson plans, or parent communication.

Output: organizer specs only, clearly separated per organizer.`

const READING_GUIDE_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above, write a compact reading guide (teacher-facing wording OK).

Scope (strict), output exactly these four labelled blocks, in this order, and nothing else:

[OVERVIEW]
3–4 sentences stating topic, purpose, and what to notice.

[BEFORE READING]
3–5 very short prompts. Each prompt must reference a specific element of THIS text (a person, term, event, or question found in the material)—not a generic reading strategy question.

[DURING READING]
3–5 very short cues. Each cue must name something specific to watch for in THIS text (a key term, a turning point, a cause, a named character)—not generic instructions like "look for important words".

[AFTER READING]
3–5 very short checks (choose, match, draw, or brief oral / written answer). At least ONE after-reading prompt must be metacognitive — it asks the student to reflect on their own reading process (e.g. "Which part was hardest to understand? What did you do when you got stuck?").

Do not: reproduce or rewrite the full passage, add glossary tables, formal assessment sections, graphic organizer blueprints, multisensory schemes, or parent notes.

Output: those four labelled blocks only.`

const MULTISENSORY_ACTIVITIES_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above, list 5–7 multisensory follow-up activities (oral, movement, touch, visuals, short games — low sustained reading / writing).

Scope (strict): numbered activities only.

For EACH activity, include:
- Primary sensory channel label in brackets at the start: [Auditory], [Kinaesthetic], [Visual], or [Tactile].
- A one-line learning goal that names a specific idea or skill from the Teacher-provided material (not a generic cognitive skill like "improve memory").
- Approximate time: X minutes (one line).
- Materials: classroom-realistic; assume a standard classroom with NO individual student devices unless the Teacher-provided material itself mentions them.
- Teacher steps in 3–5 short lines.

Across your 5–7 activities, cover at least 3 different sensory channels.

Do not: rewrite the passage, add glossary, formal tests, reading-guide sections, graphic organizer templates, or parent communication.

Output: the numbered activity list only.`

const CREATIVITY_MODE_STORAGE_KEY = 'customPromptCreativityMode'
const ANALYSIS_MODEL_STORAGE_KEY = 'customPromptAnalysisModel'
const TRANSLATION_MODEL_STORAGE_KEY = 'customPromptTranslationModel'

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

function readStoredModel(storageKey: string, fallback: string): string {
  try {
    const value = localStorage.getItem(storageKey)?.trim()
    if (value) {
      return value
    }
  } catch {
    /* ignore */
  }
  return fallback
}

function formatModelRoleLabel(role: string | null | undefined, t: (key: string) => string): string {
  if (role === 'translation') {
    return t('aiModelRoleTranslation')
  }
  if (role === 'analysis') {
    return t('aiModelRoleAnalysis')
  }
  return role ?? ''
}

const PARENT_NOTE_PROMPT_EN = `${CRITICAL_PROFILE_BLOCK}

Task: using the Teacher-provided material above only as context, write a brief note home about an adapted reading or learning task.

Scope (strict): one cohesive note parents can read in under a minute—warm, respectful, plain language, no jargon.

Strengths-first rule: begin with ONE sentence noting something the child is doing well or showing enthusiasm for — before describing the adaptation or any challenge.

Capability-language rule: throughout the note, describe HOW the child learns best, not what they cannot do. Do not use deficit framing. Avoid "struggles with", "cannot", "has difficulty"; replace with "learns best when", "is supported by", "makes good progress with".

Include:
- 2–3 sentences on what the child is working on and why the adaptation helps.
- 2–3 concrete home supports (e.g. read-aloud, text-to-speech, talk through visuals, encourage effort).

Diagnosis guard: do not name a diagnosis in the note body unless the Teacher-provided material already names it.

Warm closing: end with ONE warm, specific closing sentence (e.g. "Thank you for your support at home — it makes a real difference.").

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

// The accessible-reading chip swaps its underlying prompt based on the kind of source text,
// because narrative, expository, and procedural material need different output shapes.
const ACCESSIBLE_READING_PROMPT_ID = 'dyslexiaAdaptation'
const ACCESSIBLE_READING_PROMPTS_BY_TYPE: Record<MaterialType, string> = {
  NARRATIVE: DYSLEXIA_ADAPTATION_PROMPT_EN,
  EXPOSITORY: EXPOSITORY_ADAPTATION_PROMPT_EN,
  PROCEDURAL: PROCEDURAL_ADAPTATION_PROMPT_EN,
}
const MATERIAL_TYPE_OPTIONS: ReadonlyArray<{ value: MaterialType; labelKey: string }> = [
  { value: 'NARRATIVE', labelKey: 'materialTypeNarrative' },
  { value: 'EXPOSITORY', labelKey: 'materialTypeExpository' },
  { value: 'PROCEDURAL', labelKey: 'materialTypeProcedural' },
]

export function CustomPromptsPage() {
  const { t, language } = useLanguage()

  const [profiles, setProfiles] = useState<StudentProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const [preferredLanguage, setPreferredLanguage] = useState('EN')
  const [creativityMode, setCreativityMode] = useState<'strict' | 'balanced' | 'creative'>(readStoredCreativityMode)
  const [analysisModel, setAnalysisModel] = useState('')
  const [translationModel, setTranslationModel] = useState('')
  const [aiModelsCatalog, setAiModelsCatalog] = useState<AiModelsCatalog | null>(null)
  const [customStudentId, setCustomStudentId] = useState<number | null>(null)
  const [customMaterial, setCustomMaterial] = useState('')
  const [customTaskPrompt, setCustomTaskPrompt] = useState('')
  const [customResult, setCustomResult] = useState<string | null>(null)
  const [resultModelUsed, setResultModelUsed] = useState<string | null>(null)
  const [resultModelRole, setResultModelRole] = useState<string | null>(null)
  const [customSubmitting, setCustomSubmitting] = useState(false)
  const [downloadingPdf, setDownloadingPdf] = useState(false)
  const [customError, setCustomError] = useState<string | null>(null)
  const [customVerificationReport, setCustomVerificationReport] = useState<CustomPromptVerificationReport | null>(null)
  const [feedbackSubmitting, setFeedbackSubmitting] = useState(false)
  const [feedbackMessage, setFeedbackMessage] = useState<string | null>(null)
  const [feedbackVerdict, setFeedbackVerdict] = useState<PromptFeedbackVerdict | null>(null)
  const [negativeReasonTags, setNegativeReasonTags] = useState<PromptFeedbackReasonTag[]>([])
  const [feedbackComment, setFeedbackComment] = useState('')
  const [feedbackSubmitted, setFeedbackSubmitted] = useState(false)
  const [feedbackContextSnapshot, setFeedbackContextSnapshot] = useState<FeedbackContextSnapshot | null>(null)
  const [selectedReadyPromptId, setSelectedReadyPromptId] = useState<string | null>(null)
  const [materialType, setMaterialType] = useState<MaterialType>('NARRATIVE')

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
    if (id === ACCESSIBLE_READING_PROMPT_ID) {
      setCustomTaskPrompt(ACCESSIBLE_READING_PROMPTS_BY_TYPE[materialType])
    } else {
      setCustomTaskPrompt(content)
    }
  }

  const handleMaterialTypeChange = (nextType: MaterialType) => {
    setMaterialType(nextType)
    if (selectedReadyPromptId === ACCESSIBLE_READING_PROMPT_ID) {
      setCustomTaskPrompt(ACCESSIBLE_READING_PROMPTS_BY_TYPE[nextType])
    }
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
        const [profilesData, modelsData] = await Promise.all([
          listStudentProfiles(),
          listAiModels(),
        ])
        setProfiles(profilesData)
        setAiModelsCatalog(modelsData)
        setAnalysisModel((current) =>
          current || readStoredModel(modelsData.analysis.defaultModel, modelsData.analysis.defaultModel)
        )
        setTranslationModel((current) =>
          current || readStoredModel(modelsData.translation.defaultModel, modelsData.translation.defaultModel)
        )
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

  useEffect(() => {
    if (!analysisModel) {
      return
    }
    try {
      localStorage.setItem(ANALYSIS_MODEL_STORAGE_KEY, analysisModel)
    } catch {
      /* ignore */
    }
  }, [analysisModel])

  useEffect(() => {
    if (!translationModel) {
      return
    }
    try {
      localStorage.setItem(TRANSLATION_MODEL_STORAGE_KEY, translationModel)
    } catch {
      /* ignore */
    }
  }, [translationModel])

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
    setCustomResult(null)
    setResultModelUsed(null)
    setResultModelRole(null)
    setFeedbackMessage(null)
    setFeedbackVerdict(null)
    setNegativeReasonTags([])
    setFeedbackComment('')
    setFeedbackSubmitted(false)
    setFeedbackContextSnapshot(null)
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
        readyMadePromptId: selectedReadyPromptId,
        analysisModel: analysisModel || null,
        translationModel: translationModel || null,
        materialType:
          selectedReadyPromptId === ACCESSIBLE_READING_PROMPT_ID ? materialType : null,
      }

      console.log('[CustomPrompt][Generate] Sending request payload', requestPayload)

      const result = await runCustomPrompt(requestPayload)

      console.log('[CustomPrompt][Generate] API response', result)
      if (result.errorMessage) {
        console.warn('[CustomPrompt][Generate] Response contains errorMessage', result.errorMessage)
        setCustomError(result.errorMessage)
        setCustomResult(null)
      } else {
        setCustomError(null)
      }
      setCustomVerificationReport(result.verificationReport ?? null)
      setResultModelUsed(result.modelUsed ?? null)
      setResultModelRole(result.modelRole ?? null)
      const generatedContentRaw = result.generatedContent ?? ''
      setCustomResult(generatedContentRaw)
      const resolvedPromptVersion = result.promptVersion ?? 'strict-v2'
      const generatedContent = generatedContentRaw.trim()
      const correlationId = result.correlationId?.trim() ?? ''
      if (generatedContent && correlationId) {
        try {
          const [promptHash, outputHash] = await Promise.all([
            makeSha256LikeHash(customTaskPrompt),
            makeSha256LikeHash(generatedContentRaw),
          ])
          setFeedbackContextSnapshot({
            correlationId,
            studentProfileId: studentProfileIdForApi,
            preferredLanguage,
            creativityMode,
            promptVersion: resolvedPromptVersion,
            promptHash,
            outputHash,
            verificationSnapshot: result.verificationReport ?? null,
          })
        } catch (hashErr) {
          // Hashing is best-effort metadata for feedback. Never let it
          // override a successful generation with a scary error message.
          console.warn('[CustomPrompt][Generate] Hashing failed; feedback disabled', hashErr)
          setFeedbackContextSnapshot(null)
        }
      } else {
        setFeedbackContextSnapshot(null)
        if (generatedContent && !correlationId) {
          setFeedbackMessage(t('feedbackMissingContext'))
        }
      }
    } catch (err) {
      console.error('[CustomPrompt][Generate] Request failed', err)
      setCustomError(t('couldNotGenerate'))
      setCustomResult(null)
      setResultModelUsed(null)
      setResultModelRole(null)
      setCustomVerificationReport(null)
      setFeedbackContextSnapshot(null)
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
    // Fallback for non-secure contexts where crypto.subtle is unavailable.
    // btoa() only accepts Latin1, so encode to UTF-8 bytes first to support
    // Cyrillic/Hebrew/Chinese/emoji input without throwing InvalidCharacterError.
    try {
      const bytes = new TextEncoder().encode(input)
      let binary = ''
      for (let i = 0; i < bytes.length; i += 1) {
        binary += String.fromCharCode(bytes[i])
      }
      return `sha256:${btoa(binary).slice(0, 24)}`
    } catch {
      // Last-resort deterministic fingerprint (FNV-1a 32-bit over UTF-16 code units).
      let hash = 0x811c9dc5
      for (let i = 0; i < input.length; i += 1) {
        hash ^= input.charCodeAt(i)
        hash = (hash + ((hash << 1) + (hash << 4) + (hash << 7) + (hash << 8) + (hash << 24))) >>> 0
      }
      return `sha256:fnv1a-${hash.toString(16).padStart(8, '0')}`
    }
  }

  const sendFeedback = async () => {
    if (!customResult?.trim() || !feedbackVerdict) {
      return
    }
    if (!feedbackContextSnapshot) {
      setFeedbackMessage(t('feedbackMissingContext'))
      return
    }
    if (feedbackSubmitted) {
      setFeedbackMessage(t('feedbackAlreadySubmitted'))
      return
    }
    if (feedbackVerdict === 'NEEDS_IMPROVEMENT' && negativeReasonTags.length === 0) {
      setFeedbackMessage(t('feedbackNegativeReasonRequired'))
      return
    }
    setFeedbackSubmitting(true)
    setFeedbackMessage(null)
    try {
      const response = await submitCustomPromptFeedback({
        correlationId: feedbackContextSnapshot.correlationId,
        studentProfileId: feedbackContextSnapshot.studentProfileId,
        preferredLanguage: feedbackContextSnapshot.preferredLanguage,
        creativityMode: feedbackContextSnapshot.creativityMode,
        promptVersion: feedbackContextSnapshot.promptVersion,
        promptHash: feedbackContextSnapshot.promptHash,
        outputHash: feedbackContextSnapshot.outputHash,
        verdict: feedbackVerdict,
        reasonTags: feedbackVerdict === 'GOOD' ? [] : negativeReasonTags,
        comment: feedbackComment.trim() ? feedbackComment.trim() : null,
        verificationSnapshot: feedbackContextSnapshot.verificationSnapshot,
      })
      setFeedbackMessage(response.message)
      if (response.accepted) {
        setFeedbackSubmitted(true)
      }
    } catch (err) {
      console.error(err)
      setFeedbackMessage(t('feedbackSubmitFailed'))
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
                  {selectedReadyPromptId === ACCESSIBLE_READING_PROMPT_ID && (
                    <div style={{ marginTop: '0.75rem' }}>
                      <span style={{ fontWeight: 600, fontSize: '0.9rem', display: 'block', marginBottom: '0.4rem' }}>
                        {t('materialTypeLabel')}
                      </span>
                      <div
                        role="radiogroup"
                        aria-label={t('materialTypeLabel')}
                        style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}
                      >
                        {MATERIAL_TYPE_OPTIONS.map((option) => {
                          const isActive = materialType === option.value
                          return (
                            <button
                              key={option.value}
                              type="button"
                              role="radio"
                              aria-checked={isActive}
                              className={`secondary-button ready-prompt-chip${isActive ? ' is-selected' : ''}${language === 'KA' ? ' ready-prompt-chip--ka' : ''}`}
                              onClick={() => handleMaterialTypeChange(option.value)}
                            >
                              {t(option.labelKey)}
                            </button>
                          )
                        })}
                      </div>
                      <p style={{ margin: '0.4rem 0 0', fontSize: '0.8rem', color: '#6b7280' }}>
                        {t('materialTypeHint')}
                      </p>
                    </div>
                  )}
                </div>
                <textarea
                  id="customTaskPrompt"
                  className="form-textarea"
                  rows={4}
                  value={customTaskPrompt}
                  onChange={(e) => {
                    setCustomTaskPrompt(e.target.value)
                    if (selectedReadyPromptId) {
                      setSelectedReadyPromptId(null)
                    }
                  }}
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

              <div className="form-field">
                <label className="form-label" htmlFor="analysisModelSelect">
                  {t('aiModelAnalysisLabel')}
                </label>
                <select
                  id="analysisModelSelect"
                  className="form-select"
                  value={analysisModel}
                  onChange={(e) => setAnalysisModel(e.target.value)}
                  disabled={!aiModelsCatalog}
                >
                  {(aiModelsCatalog?.analysis.options ?? []).map((modelId) => (
                    <option key={modelId} value={modelId}>
                      {modelId}
                    </option>
                  ))}
                </select>
                <p style={{ marginTop: '0.35rem', fontSize: '0.82rem', color: '#6b7280' }}>
                  {t('aiModelAnalysisHelp')}
                </p>
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="translationModelSelect">
                  {t('aiModelTranslationLabel')}
                </label>
                <select
                  id="translationModelSelect"
                  className="form-select"
                  value={translationModel}
                  onChange={(e) => setTranslationModel(e.target.value)}
                  disabled={!aiModelsCatalog}
                >
                  {(aiModelsCatalog?.translation.options ?? []).map((modelId) => (
                    <option key={modelId} value={modelId}>
                      {modelId}
                    </option>
                  ))}
                </select>
                <p style={{ marginTop: '0.35rem', fontSize: '0.82rem', color: '#6b7280' }}>
                  {t('aiModelTranslationHelp')}
                </p>
              </div>

              {customError && (
                <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                  <p className="error-text">{customError}</p>
                </div>
              )}

              {resultModelUsed && (customResult || customError) && (
                <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                  <div
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: '0.35rem',
                      padding: '0.35rem 0.65rem',
                      borderRadius: '9999px',
                      background: '#eff6ff',
                      border: '1px solid #bfdbfe',
                      color: '#1d4ed8',
                      fontSize: '0.82rem',
                      fontWeight: 500,
                    }}
                  >
                    {t('modelUsedIndicator')
                      .replace('{model}', resultModelUsed)
                      .replace('{role}', formatModelRoleLabel(resultModelRole, t))}
                  </div>
                </div>
              )}

            {customVerificationReport && (
              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <details>
                  <summary>{t('customVerificationReport')}</summary>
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
                    {customVerificationReport.modelUsed && (
                      <p style={{ margin: '0 0 0.75rem', color: '#1d4ed8', fontWeight: 500 }}>
                        {t('modelUsedIndicator')
                          .replace('{model}', customVerificationReport.modelUsed)
                          .replace(
                            '{role}',
                            formatModelRoleLabel(customVerificationReport.modelRole, t)
                          )}
                      </p>
                    )}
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
                      onClick={() => setFeedbackVerdict('GOOD')}
                      disabled={feedbackSubmitting || feedbackSubmitted}
                      aria-pressed={feedbackVerdict === 'GOOD'}
                      style={{ borderWidth: feedbackVerdict === 'GOOD' ? 2 : 1 }}
                    >
                      {t('feedbackGood')}
                    </button>
                    <button
                      type="button"
                      className="secondary-button"
                      onClick={() => setFeedbackVerdict('NEEDS_IMPROVEMENT')}
                      disabled={feedbackSubmitting || feedbackSubmitted}
                      aria-pressed={feedbackVerdict === 'NEEDS_IMPROVEMENT'}
                      style={{ borderWidth: feedbackVerdict === 'NEEDS_IMPROVEMENT' ? 2 : 1 }}
                    >
                      {t('feedbackNeedsImprovement')}
                    </button>
                  </div>
                  {feedbackVerdict === 'NEEDS_IMPROVEMENT' && (
                    <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap', marginBottom: '0.75rem' }}>
                      {[
                        ['TOO_GENERIC', t('feedbackReasonTooGeneric')],
                        ['WRONG_LANGUAGE', t('feedbackReasonWrongLanguage')],
                        ['MISSED_TASK', t('feedbackReasonMissedTask')],
                        ['FORMATTING', t('feedbackReasonFormatting')],
                        ['OTHER', t('feedbackReasonOther')],
                      ].map(([key, label]) => {
                        const typedKey = key as PromptFeedbackReasonTag
                        const selected = negativeReasonTags.includes(typedKey)
                        return (
                          <button
                            key={key}
                            type="button"
                            className="secondary-button"
                            onClick={() => toggleReasonTag(typedKey)}
                            disabled={feedbackSubmitting || feedbackSubmitted}
                            style={{ opacity: selected ? 1 : 0.7, borderWidth: selected ? 2 : 1 }}
                          >
                            {label}
                          </button>
                        )
                      })}
                    </div>
                  )}
                  <div className="form-field" style={{ marginBottom: '0.75rem' }}>
                    <label className="form-label" htmlFor="feedbackComment">
                      {t('feedbackCommentLabel')}
                    </label>
                    <textarea
                      id="feedbackComment"
                      className="form-textarea"
                      rows={3}
                      value={feedbackComment}
                      onChange={(e) => setFeedbackComment(e.target.value)}
                      placeholder={t('feedbackCommentPlaceholder')}
                      disabled={feedbackSubmitting || feedbackSubmitted}
                    />
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'flex-start', marginBottom: '0.75rem' }}>
                    <button
                      type="button"
                      className="primary-button"
                      onClick={() => void sendFeedback()}
                      disabled={feedbackSubmitting || feedbackSubmitted || !feedbackVerdict}
                    >
                      {feedbackSubmitting ? t('feedbackSubmitting') : t('feedbackSubmit')}
                    </button>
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
                      background: '#e8eaed',
                    }}
                  >
                    <DocumentMarkdownPreview content={customResult} />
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

