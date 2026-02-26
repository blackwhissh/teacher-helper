# AI Implementation Guide - Teacher Helper MVP

## Overview

This document provides technical guidance for implementing AI capabilities in the Teacher Helper MVP using Large Language Models (LLMs).

## AI Service Selection

### Recommended: OpenAI GPT-4 Turbo
- **Why:** Best balance of quality, cost, and API reliability
- **Model:** `gpt-4-turbo-preview` or `gpt-4-0125-preview`
- **Fallback:** `gpt-3.5-turbo` for simpler tasks (cost optimization)
- **API:** https://platform.openai.com/docs/api-reference

### Alternative Options
- **Anthropic Claude 3:** Excellent for long-form content, strong safety features
- **Google Gemini Pro:** Good performance, competitive pricing
- **Azure OpenAI:** Enterprise option with data residency controls

### Language Support (English & Georgian)

- All AI-powered features must support **English (en)** and **Georgian (ka)** for:
  - Unit descriptions and content
  - Student profile notes
  - Generated unit plans, activities, and assignments
- Recommended approach:
  - Maintain prompts primarily in English (for model reliability).
  - Add **explicit instructions** to the prompt about the desired response language.
  - Use a `targetLanguage` parameter (e.g., `"en"`, `"ka"`) in all AI service methods.
  - Optionally detect input language and set a sensible default if the teacher does not choose one.

## Additional Information Field

The **Additional Information/Description** field is an optional but powerful feature that allows teachers to provide specific context about their unit. This field significantly enhances AI generation quality by:

- **Providing Subject-Specific Context:** Teachers can specify technologies, languages, topics, or methodologies
- **Improving Relevance:** AI can generate content that directly addresses the teacher's specific needs
- **Enabling Customization:** Allows for more tailored unit plans without extensive manual editing

### Examples by Subject:

**Computer Science:**
- "Python programming, focusing on data structures (lists, dictionaries, tuples) and basic algorithms (sorting, searching)"
- "Web development using HTML, CSS, and JavaScript. Focus on responsive design principles"
- "Java programming with object-oriented concepts, inheritance, and polymorphism"

**Mathematics:**
- "Quadratic equations and their real-world applications in physics and engineering"
- "Statistics and probability with focus on data analysis and interpretation"

**Sciences:**
- "Chemistry: Acid-base reactions with hands-on laboratory experiments"
- "Biology: Cell structure and function, including microscopy techniques"

**Language & Literature:**
- "Shakespeare's Macbeth with focus on themes of ambition and power"
- "Poetry analysis: Romantic era poets including Wordsworth and Coleridge"

**Implementation Note:** Always check if `additionalInfo` exists before including it in prompts. When present, it should be prominently featured to guide AI generation.

## Core AI Use Cases

### 1. Statement of Inquiry Generation

**Input:**
```json
{
  "subject": "Computer Science",
  "program": "MYP",
  "grade": 9,
  "keyConcept": "Systems",
  "relatedConcepts": ["Logic", "Algorithms"],
  "globalContext": "Scientific and Technical Innovation",
  "unitTitle": "Programming Fundamentals",
  "additionalInfo": "Python programming language, focusing on data structures (lists, dictionaries) and basic algorithms (sorting, searching)"
}
```

**Prompt Template:**
```
You are an expert IB {program} curriculum designer. Generate a Statement of Inquiry for:

Subject: {subject}
Grade: {grade}
Key Concept: {keyConcept}
Related Concepts: {relatedConcepts}
Global Context: {globalContext}
Unit Topic: {unitTitle}
{additionalInfo ? `Additional Information: ${additionalInfo}` : ''}

Requirements:
- Connect the key concept and related concepts meaningfully
- Be age-appropriate for grade {grade}
- Be clear, concise, and inspiring
- Align with IB {program} standards
- {additionalInfo ? `Incorporate the specific topics, technologies, or focus areas mentioned in the additional information.` : ''}
- Maximum 2 sentences

Generate only the Statement of Inquiry, no additional explanation.
```

**Expected Output:**
```
Students will explore how patterns in algebraic expressions reveal relationships between mathematical concepts, enabling them to understand how identities and relationships can be represented and generalized.
```

### 2. Inquiry Questions Generation

**Prompt Template:**
```
Generate three inquiry questions for an IB {program} unit:

Unit: {unitTitle}
Subject: {subject}
Grade: {grade}
Key Concept: {keyConcept}
Related Concepts: {relatedConcepts}
{additionalInfo ? `Additional Information: ${additionalInfo}` : ''}

Generate:
1. One factual question (what, when, where, who)
2. One conceptual question (why, how)
3. One debatable question (open-ended, multiple perspectives)

{additionalInfo ? `Ensure questions relate to the specific topics, technologies, or focus areas mentioned in the additional information.` : ''}

Format as JSON:
{
  "factual": "...",
  "conceptual": "...",
  "debatable": "..."
}
```

### 3. Learning Objectives Generation

**Prompt Template:**
```
Generate learning objectives for an IB {program} {subject} unit:

Unit: {unitTitle}
Grade: {grade}
Key Concept: {keyConcept}
Related Concepts: {relatedConcepts}
Duration: {duration} weeks
{additionalInfo ? `Additional Information: ${additionalInfo}` : ''}

Generate 4-6 learning objectives that:
- Align with IB {program} {subject} standards
- Are specific and measurable
- Cover different levels of understanding (remember, understand, apply, analyze, evaluate, create)
- Are age-appropriate for grade {grade}
{additionalInfo ? `- Specifically address the topics, technologies, or focus areas mentioned in the additional information` : ''}

Format as a numbered list.
```

### 4. Unit Metadata Inference from Description

This use case powers the "description-only" workflow where the teacher inputs only a rich description and AI infers IB metadata (Global Context, ATL skills, etc.).

**Input:**
```json
{
  "program": "MYP",
  "grade": 9,
  "subject": "Computer Science",
  "unitDescription": "Students will learn Python programming focusing on lists, dictionaries, simple games, and basic algorithms like searching and sorting. They will work in pairs and complete a small project.",
  "schoolContext": "International school, IB MYP, mixed-ability class",
  "targetLanguage": "ka"
}
```

**Prompt Template:**
```
You are an expert IB {program} curriculum designer. Based on the following unit description, infer the most appropriate IB metadata.

The target language for the output is: {targetLanguage}.
If {targetLanguage} is "ka", produce all labels, text, and descriptions in **Georgian** while preserving IB concepts accurately.

Unit Description:
{unitDescription}

Context:
- Program: {program}
- Grade: {grade}
- Subject: {subject}
- Additional School Context: {schoolContext}

Generate the following as JSON:
{
  "suggestedKeyConcept": "...",
  "suggestedRelatedConcepts": ["...", "..."],
  "suggestedGlobalContext": "...", // for MYP
  "suggestedPYPTheme": "...",      // if applicable
  "suggestedATLClusters": ["Thinking", "Communication", ...],
  "suggestedATLSkills": ["...", "..."],
  "draftStatementOfInquiry": "...",
  "draftInquiryQuestions": {
    "factual": ["..."],
    "conceptual": ["..."],
    "debatable": ["..."]
  },
  "notes": "Any assumptions or clarifications you made."
}

Ensure suggestions strictly follow IB {program} philosophy and are age-appropriate for grade {grade}.
Respond **only** in the target language specified.
```

### 5. Special Needs Adaptation

**Prompt Template:**
```
You are an expert in inclusive education and special needs accommodations. Adapt this unit plan for a student with specific learning needs.

Student Profile:
- Condition: {condition} (e.g., ADHD, Autism, Dyslexia)
- Grade: {grade}
- Strengths: {strengths}
- Learning Style: {learningStyle}
- Previous Accommodations: {previousAccommodations}

Original Unit Plan:
{unitPlan}

Generate an adapted version that includes:
1. Modified unit plan with specific accommodations
2. Chunked lesson structure (if applicable)
3. Modified assignment instructions
4. Suggested visual supports or scaffolds
5. Assessment modifications

For {condition}, ensure you include:
{conditionSpecificGuidelines}
```

**Condition-Specific Guidelines:**

**ADHD:**
- Chunked tasks with clear breaks
- Movement opportunities
- Clear, concise instructions
- Frequent check-ins
- Executive function supports

**Autism:**
- Visual schedules
- Predictable routines
- Explicit instructions
- Reduced sensory overload
- Special interest integration

**Dyslexia:**
- Multi-modal instruction
- Reduced reading load
- Alternative formats
- Extended time
- Assistive technology suggestions

### 6. Lesson Plan Sequence Generation

**Prompt Template:**
```
Generate a lesson sequence for an IB {program} unit:

Unit: {unitTitle}
Subject: {subject}
Grade: {grade}
Duration: {duration} weeks
Learning Objectives: {learningObjectives}
{additionalInfo ? `Additional Information: ${additionalInfo}` : ''}

Generate a {duration}-week lesson sequence with:
- Weekly overview
- Daily lesson objectives
- Key activities
- Assessment checkpoints
- Resources needed
{additionalInfo ? `- Ensure activities and resources align with the specific topics, technologies, or focus areas mentioned in the additional information` : ''}

Format as structured JSON with weeks and lessons.
```

### 7. PDF-Based Unit Plan Processing (for Special Needs Generation)

This use case supports uploading an existing unit plan (PDF) and generating adapted versions for special needs students.

#### 7.1 PDF Extraction Layer (Non-AI)
- Use a PDF processing library (e.g., PDFBox, Tika) to:
  - Extract raw text.
  - Identify headings, tables, and sections where possible.
  - Optionally detect language.
- Normalize into a structured internal format:
```json
{
  "title": "...",
  "programme": "MYP",
  "subject": "Science",
  "grade": 8,
  "sections": {
    "overview": "...",
    "objectives": "...",
    "content": "...",
    "activities": "...",
    "assessments": "...",
    "resources": "..."
  },
  "rawText": "full plain text for fallback"
}
```

#### 7.2 AI Interpretation of Existing Unit Plan

**Prompt Template:**
```
You are an expert IB {program} curriculum designer. Analyze the following existing unit plan and extract its key pedagogical elements.

The target language for the output is: {targetLanguage}.
If {targetLanguage} is "ka", produce all labels, text, and descriptions in Georgian while preserving IB concepts accurately.

Structured Unit Plan:
{structuredUnitJson}

Generate a concise JSON summary in the target language:
{
  "unitTitle": "...",
  "program": "...",
  "subject": "...",
  "grade": "...",
  "keyConcepts": ["...", "..."],
  "relatedConcepts": ["...", "..."],
  "globalContext": "...",
  "atlSkills": ["...", "..."],
  "learningObjectives": ["...", "..."],
  "mainActivities": ["...", "..."],
  "assessments": {
    "formative": ["...", "..."],
    "summative": ["...", "..."]
  }
}
```

#### 7.3 AI Generation of Special Needs Adaptations from PDF

**Prompt Template:**
```
You are an expert in inclusive education and IB curriculum design. Using the extracted unit plan summary and student profile, generate adapted materials.

The target language for the output is: {targetLanguage}.
If {targetLanguage} is "ka", generate all descriptions and student-facing text in Georgian while preserving IB terminology as needed.

Unit Plan Summary:
{unitPlanSummaryJson}

Student Profile:
- Condition: {condition}
- Grade: {grade}
- Strengths: {strengths}
- Needs: {needs}
- Preferred Learning Style: {learningStyle}

Generate a JSON object with all text fields in the target language:
{
  "adaptedUnitOverview": "...",
  "adaptedActivities": [
    {
      "originalActivity": "...",
      "adaptedVersion": "...",
      "supports": ["...", "..."]
    }
  ],
  "adaptedAssignments": [
    {
      "originalAssignment": "...",
      "adaptedAssignment": "...",
      "assessmentAdjustments": ["...", "..."]
    }
  ],
  "generalRecommendations": ["...", "..."]
}

Ensure all adaptations are realistic for a typical classroom and aligned with IB {program} principles.
```

## Implementation Architecture

### Backend Structure

```
backend/
├── ai/
│   ├── clients/
│   │   ├── openai_client.js
│   │   └── llm_interface.js
│   ├── prompts/
│   │   ├── unit_plan_prompts.js
│   │   ├── special_needs_prompts.js
│   │   └── inquiry_prompts.js
│   ├── services/
│   │   ├── unit_plan_generator.js
│   │   ├── adaptation_service.js
│   │   └── content_validator.js
│   └── utils/
│       ├── prompt_builder.js
│       └── response_parser.js
```

### Example Service Implementation (Node.js)

```javascript
// ai/services/unit_plan_generator.js
const OpenAI = require('openai');
const { buildStatementOfInquiryPrompt } = require('../prompts/unit_plan_prompts');

class UnitPlanGenerator {
  constructor() {
    this.client = new OpenAI({
      apiKey: process.env.OPENAI_API_KEY
    });
  }

  async generateStatementOfInquiry(params) {
    const prompt = buildStatementOfInquiryPrompt(params);
    
    try {
      const response = await this.client.chat.completions.create({
        model: "gpt-4-turbo-preview",
        messages: [
          {
            role: "system",
            content: "You are an expert IB curriculum designer."
          },
          {
            role: "user",
            content: prompt
          }
        ],
        temperature: 0.7,
        max_tokens: 200
      });

      return response.choices[0].message.content.trim();
    } catch (error) {
      console.error('AI generation error:', error);
      throw new Error('Failed to generate Statement of Inquiry');
    }
  }

  async generateInquiryQuestions(params) {
    // Similar implementation
  }

  async generateLearningObjectives(params) {
    // Similar implementation
  }
}

module.exports = UnitPlanGenerator;
```

### Example Prompt Builder

```javascript
// ai/prompts/unit_plan_prompts.js
function buildStatementOfInquiryPrompt(params) {
  const additionalInfoSection = params.additionalInfo 
    ? `Additional Information: ${params.additionalInfo}\n` 
    : '';
  
  const additionalInfoRequirement = params.additionalInfo
    ? `- Incorporate the specific topics, technologies, or focus areas mentioned in the additional information.\n`
    : '';

  return `You are an expert IB ${params.program} curriculum designer. Generate a Statement of Inquiry for:

Subject: ${params.subject}
Grade: ${params.grade}
Key Concept: ${params.keyConcept}
Related Concepts: ${params.relatedConcepts.join(', ')}
Global Context: ${params.globalContext}
Unit Topic: ${params.unitTitle}
${additionalInfoSection}
Requirements:
- Connect the key concept and related concepts meaningfully
- Be age-appropriate for grade ${params.grade}
- Be clear, concise, and inspiring
- Align with IB ${params.program} standards
${additionalInfoRequirement}- Maximum 2 sentences

Generate only the Statement of Inquiry, no additional explanation.`;
}

module.exports = {
  buildStatementOfInquiryPrompt
};
```

## Error Handling & Fallbacks

### Strategy
1. **Primary:** GPT-4 Turbo for quality
2. **Fallback:** GPT-3.5 Turbo for cost/speed
3. **Final Fallback:** Template-based generation

### Implementation
```javascript
async function generateWithFallback(prompt, params) {
  try {
    return await generateWithGPT4(prompt, params);
  } catch (error) {
    console.warn('GPT-4 failed, trying GPT-3.5:', error);
    try {
      return await generateWithGPT35(prompt, params);
    } catch (error2) {
      console.error('All AI generation failed, using template');
      return generateFromTemplate(params);
    }
  }
}
```

## Cost Optimization

### Strategies
1. **Caching:** Cache common generations (e.g., standard inquiry questions)
2. **Token Limits:** Set appropriate max_tokens for each use case
3. **Model Selection:** Use GPT-3.5 for simpler tasks
4. **Batch Processing:** Group similar requests
5. **Streaming:** Use streaming for better UX (perceived performance)

### Estimated Costs (OpenAI)
- GPT-4 Turbo: ~$0.01 per Statement of Inquiry
- GPT-3.5 Turbo: ~$0.001 per Statement of Inquiry
- Full Unit Plan: ~$0.10-0.50 (depending on complexity)

## Quality Assurance

### Validation Steps
1. **Content Check:** Verify IB alignment
2. **Age Appropriateness:** Validate for grade level
3. **Length Check:** Ensure appropriate length
4. **Format Validation:** Check JSON/structure if needed
5. **Human Review:** Always require teacher approval

### Example Validator
```javascript
function validateStatementOfInquiry(statement, params) {
  const checks = {
    length: statement.length > 50 && statement.length < 300,
    hasKeyConcept: statement.toLowerCase().includes(params.keyConcept.toLowerCase()),
    ageAppropriate: checkAgeAppropriateness(statement, params.grade)
  };
  
  return {
    valid: Object.values(checks).every(v => v === true),
    checks
  };
}
```

## Security & Privacy

### Data Handling
- **No PII in Prompts:** Never include student names or identifiers
- **API Key Security:** Store in environment variables, never commit
- **Rate Limiting:** Implement to prevent abuse
- **Audit Logging:** Log all AI generations (without sensitive data)

### Compliance
- Review OpenAI's data usage policy
- Consider Azure OpenAI for data residency requirements
- Implement data retention policies
- Ensure GDPR/FERPA compliance

## Testing Strategy

### Unit Tests
- Test prompt building functions
- Test response parsing
- Test error handling

### Integration Tests
- Test full generation pipeline
- Test with mock API responses
- Test fallback mechanisms

### Quality Tests
- Generate sample outputs and review
- Compare outputs across different models
- Validate against IB standards

## Monitoring & Analytics

### Metrics to Track
- Generation success rate
- Average generation time
- Cost per generation
- User satisfaction (thumbs up/down)
- Regeneration frequency (indicates quality issues)

### Implementation
```javascript
async function trackGeneration(useCase, success, cost, duration) {
  await analytics.track({
    event: 'ai_generation',
    properties: {
      useCase,
      success,
      cost,
      duration,
      timestamp: new Date()
    }
  });
}
```

## Next Steps

1. Set up OpenAI API account and get API key
2. Implement basic client wrapper
3. Create prompt templates for MVP features
4. Build generation services
5. Implement caching layer
6. Add error handling and fallbacks
7. Set up monitoring and analytics
8. Test with real IB educators

## Resources

- [OpenAI API Documentation](https://platform.openai.com/docs)
- [Prompt Engineering Guide](https://platform.openai.com/docs/guides/prompt-engineering)
- [IB Programme Standards](https://www.ibo.org/programmes/)
- [Inclusive Education Best Practices](https://www.ibo.org/contentassets/1cdf850e3664473ea7a5e65946ae3ae/inclusive-education-policy-en.pdf)
