# Special Needs Unit Planning & Adaptation - Functional Specification

## Overview

This document focuses specifically on the functionality for **special case students**, covering:

- Creation and management of **student profiles** (learning needs, conditions, strengths, etc.)
- **Using AI to adapt** unit plans and assignments based on those profiles
- **Importing existing unit plans (PDF)** and generating differentiated materials for special students
- Working in **both English and Georgian** (ka) for input, parsing, and generation

This is a functional/UX-oriented spec to guide both backend (Java/Spring) and frontend (React) implementation.

---

## 1. Special Student Profile Management

### 1.1 Goals

- Provide a **central place** to store information about students who need accommodations or modifications.
- Allow teachers and support staff to **reuse profiles** across many units and subjects.
- Give AI **structured inputs** so adaptations are consistent, explainable, and aligned with best practices.

### 1.2 Core Data Model (Conceptual)

**StudentProfile**
- `id` (string/UUID)
- `teacherId` / `schoolId` (ownership/scoping)
- `studentCode` (optional anonymized code, no full name required)
- `program` (PYP / MYP / DP)
- `gradeYear` (e.g., 4, 7, 11)
- `conditions` (array of enums, e.g. `["AUTISM", "ADHD", "DYSLEXIA"]`)
- `primaryCondition` (enum)
- `diagnosisDetails` (optional text; avoid sensitive medical details where possible)
- `strengths` (array of short text items)
- `interests` (array of short text items)
- `preferredLearningStyles` (array; e.g., `["VISUAL", "AUDITORY", "KINESTHETIC"]`)
- `sensoryConsiderations` (text; e.g., noise, light, crowded spaces)
- `communicationPreferences` (text; e.g., clearer instructions, visuals first, etc.)
- `executiveFunctionNeeds` (text; organization, planning, time management)
- `previousAccommodations` (array of text; what has been tried and worked)
- `avoidStrategies` (array of text; strategies that do NOT work for this student)
- `notesForAI` (text; teacher guidance for the AI, e.g. “avoid too much writing”, “keep instructions short”)
- `preferredLanguage` (enum: `EN`, `KA`, `MIXED`) – used to bias AI output language and style
- `createdAt` / `updatedAt`

### 1.3 Profile Creation UI Flow

**Entry point options:**
- From main nav: `Special Students` → `Create Profile`
- From unit planning flow: `Add special student` → `Create new profile`

**Steps:**
1. **Basic Info**
   - Program (PYP/MYP/DP)
   - Grade/Year
   - Student code/alias (no real name required)
2. **Conditions & Needs**
   - Checkboxes for common conditions: Autism, ADHD, Dyslexia, Anxiety, etc.
   - Optional text for “Other condition”
3. **Strengths & Interests**
   - Free-text tags (e.g., “great with computers”, “loves drawing”, “good at oral presentations”)
4. **Learning & Sensory Profile**
   - Preferred learning styles (multi-select)
   - Sensory considerations (text)
   - Communication preferences
5. **Accommodations**
   - “What has worked well?” (multi-line)
   - “What should we avoid?” (multi-line)
6. **Notes for AI**
   - Single text field that is passed into prompts to fine-tune adaptations.
7. **Save**
   - Profile is saved and becomes selectable in adaptation workflows.

### 1.4 Privacy & Access

- Profiles are **scoped** to teacher or school depending on deployment.
- No full names or highly sensitive medical data in AI prompts.
- The `studentCode` is used in UI; AI only sees abstract profile (no identifiers).

---

## 2. AI-Based Adaptation of Unit Plans

This section describes how the system uses student profiles to adapt **new or existing** unit plans.

### 2.1 Adaptation Modes

- **Mode A: Adapt a unit created inside Teacher Helper**
  - Teacher selects an internal unit plan.
  - Teacher selects one or more student profiles.
  - AI generates adapted versions.

- **Mode B: Adapt an uploaded unit plan (PDF)**
  - Teacher uploads a PDF (existing IB unit document).
  - System extracts and structures the content.
  - Teacher selects one or more student profiles.
  - AI generates adaptations based on the extracted structure.

Both modes use similar AI prompts; the only difference is the source of the unit plan (internal vs. PDF-imported).

### 2.2 Adaptation Outputs (Conceptual Model)

**AdaptedUnitPlan**
- `id`
- `baseUnitId` (internal unit ID or “pdf-import-[id]”)
- `studentProfileId` (or group profile)
- `adaptationSummary` (short explanation of main changes)
- `adaptedOverview` (text)
- `adaptedLearningObjectives` (list)
- `adaptedActivities` (list of `AdaptedActivity`)
- `adaptedAssessments` (list of `AdaptedAssessment`)
- `generalRecommendations` (list of bullet points)

**AdaptedActivity**
- `originalActivitySummary`
- `adaptedDescription`
- `supports` (visuals, organizers, sentence starters, etc.)
- `timingAdjustments` (if any)
- `groupingSuggestions` (pairs, small groups, etc.)

**AdaptedAssessment**
- `originalAssessmentSummary`
- `adaptedTaskDescription`
- `formatChanges` (oral instead of written, multiple-choice instead of open-ended, etc.)
- `timeAccommodations`
- `rubricAdjustments` (if applicable)

---

## 3. Unit Plan Upload (PDF) & AI Pipeline

### 3.1 Teacher Workflow (High-Level)

1. Teacher opens `Special Needs` or `Unit Adaptation` section.
2. Selects **“Upload existing unit plan (PDF)”**.
3. Uploads file (PDF).
4. System parses and shows a preview (title, key sections detected).
   - If PDF is in Georgian, the system still works (see 3.4 Multi-language Support).
5. Teacher confirms or lightly edits detected metadata (program, subject, grade, etc.).
6. Teacher selects target student profile(s).
7. Clicks **“Generate adapted plan”**.
8. AI produces adapted overview, activities, and assignments for each selected student.
9. Teacher reviews, edits, and saves/export.

### 3.2 Backend Stages

1. **File Storage**
   - Save original PDF to object storage with secure URLs.
2. **PDF Text Extraction**
   - Use a library (e.g., Apache PDFBox, Tika) to:
     - Extract text.
     - Detect simple structure (headings, paragraphs, tables if possible).
3. **Structuring Layer**
   - Try to map raw text into a normalized structure:
     - `overview`, `objectives`, `content`, `activities`, `assessments`, `resources`.
   - If structure is unclear, fall back to `rawText` + a best-effort outline.
4. **AI Interpretation**
   - Pass the structured JSON to an LLM (per AI guide) to get a clean **UnitPlanSummary**:
     - Title, program, subject, grade
     - Key/related concepts, ATL skills, objectives, assessments, activities.
5. **AI Adaptation (Per Student Profile)**
   - For each selected student profile:
     - Call the **“Special Needs Adaptation from PDF”** prompts (see AI guide).
     - Store `AdaptedUnitPlan` records.
6. **Return to Frontend**
   - Provide teacher with a structured, editable representation of each adaptation.

---

## 4. Detailed Flows

### 4.1 Flow: Create Special Student Profile

1. User opens `Special Students` page.
2. Clicks `Create Profile`.
3. Fills in **Basic Info**, **Conditions**, **Strengths & Interests**, **Learning Profile**, **Accommodations**, **Notes for AI**.
4. Clicks `Save`.
5. Profile is persisted and appears in:
   - `Special Students` list.
   - Unit adaptation dialogs (internal unit + PDF upload).

### 4.2 Flow: Adapt Internal Unit Plan

1. In a unit’s detail page, teacher clicks `Adapt for Special Students`.
2. Modal shows list of **student profiles** (multi-select).
3. Teacher selects one or more profiles.
4. Backend sends:
   - Unit’s structured representation.
   - Selected profile(s) data.
   - Appropriate prompt (from AI guide).
5. AI returns **AdaptedUnitPlan(s)**.
6. UI shows tabs: one per student profile with their adaptation.
7. Teacher can:
   - Edit text fields inline.
   - Regenerate specific sections (e.g., “Regenerate activities only”).
   - Save and/or export.

### 4.3 Flow: Upload PDF and Generate Special-Needs Version

1. Teacher opens `Special Needs → Upload Unit Plan (PDF)`.
2. Chooses file and uploads.
3. Backend extracts and structures content.
4. UI shows detected info (title, program, grade, key sections) for quick confirmation.
5. Teacher confirms (or edits) metadata.
6. Teacher selects one or more **student profiles**.
7. Teacher clicks `Generate`.
8. Backend runs AI pipeline:
   - Interpret unit summary from structured JSON.
   - Generate **AdaptedUnitPlan** per student.
9. UI displays a multi-tabbed editor:
   - Each tab = one student adaptation.
   - Sections: Overview, Activities, Assessments, Supports, Recommendations.
10. Teacher edits, saves, and can export to PDF/Word.

### 3.4 Multi-language Support (Georgian & English)

- **Input language detection:**
  - Use a language detection library on:
    - PDF text
    - Teacher-entered descriptions
    - Student profile notes
  - Supported languages: at minimum **English (en)** and **Georgian (ka)**.
- **Language selection rules:**
  - Each teacher can choose a **default UI language** (handled elsewhere in the app).
  - Each student profile has a `preferredLanguage` (`EN`, `KA`, `MIXED`).
  - Each unit/adaptation request passes an explicit `targetLanguage` to the AI layer.
- **AI behavior:**
  - If `targetLanguage = EN`: prompts and outputs are in English.
  - If `targetLanguage = KA`: system prompts are in English, but the **instructions to the model** say: “Respond entirely in Georgian” and/or provide Georgian examples.
  - For `MIXED`: high-level structure and headings may be in English, while tasks/instructions for students can be requested in Georgian.
- **UI considerations:**
  - Teachers can switch the output language of an adaptation (e.g., regenerate in Georgian).
  - When importing mixed-language PDFs (e.g., English template with Georgian content), the system keeps headings as-is but generates adapted content in the requested `targetLanguage`.

---

## 5. AI Prompt Integration (High-Level)

Implementation details are in `AI_IMPLEMENTATION_GUIDE.md`; this section explains how they tie into these features.

### 5.1 From Profile + Unit → AI Inputs

For any adaptation request, the backend will send an LLM a payload including:

- **Student profile slice (sanitized):**
  - Conditions
  - Strengths & interests
  - Preferred learning styles
  - Previous accommodations
  - Notes for AI
- **Unit representation:**
  - Either internally-structured unit OR PDF-derived `UnitPlanSummary` JSON.

Prompts explicitly instruct the model to:
- Preserve original **learning goals** and IB alignment.
- Adjust **format, scaffolding, and supports**, not just simplify content.
- Make adaptations realistic for a typical IB classroom.

### 5.2 Safety & Control

- All adaptations are **drafts** and must be reviewed by a teacher.
- The system can show **diff views** (original vs adapted) for transparency.
- Teachers can rate AI suggestions to improve future prompt tuning.

---

## 6. Non-Functional Requirements

- **Performance:**
  - PDF extraction should complete within a few seconds for typical (5–20 page) unit plans.
  - AI responses should stream or show a loading indicator with timeouts and retry logic.
- **Reliability:**
  - If AI fails, keep extracted unit and allow teacher to proceed manually.
  - Partial failures (one student adaptation fails) should not break others.
- **Security & Privacy:**
  - No direct student names or IDs sent to AI.
  - Profiles stored with encryption at rest.
  - Clear data retention policies for uploaded PDFs and adaptations.
- **Auditability:**
  - Log which teacher generated which adaptations and when.
  - Track AI prompt templates and versions used.

---

## 7. Implementation Priorities (MVP vs Later)

### MVP Scope (Recommended)
- Create and store **StudentProfile** objects.
- Adapt **internal unit plans** using profiles (Mode A).
- Basic PDF upload → text extraction → **single-unit summary**.
- Basic PDF → single-student adaptation (no bulk yet).

### Post-MVP Improvements
- Batch adaptation for multiple students at once (with good UX).
- Smarter PDF structure detection (tables, IB-specific sections).
- Diff view between original and adapted versions.
- Template-based export for adapted plans (school-specific formats).

---

This specification should be read together with:
- `PROJECT_DOCUMENTATION.md` (overall product)
- `AI_IMPLEMENTATION_GUIDE.md` (AI prompts and backend patterns)
*** End Patch" }>>
