# Teacher Helper - IB Program Unit Planning & Assignment Generator

## Project Overview

Teacher Helper is a comprehensive web application designed to assist educators in the International Baccalaureate (IB) programs - Primary Years Programme (PYP), Middle Years Programme (MYP), and Diploma Programme (DP). The platform automates and enhances the creation of unit plans, lesson plans, and student assignments while providing specialized support for students with diverse learning needs and mental health conditions.

## Mission Statement

To empower IB educators by providing intelligent, personalized, and inclusive educational planning tools that save time while ensuring high-quality, differentiated instruction for all students, including those with special learning needs.

---

## Core Features

> **Note:** All core features leverage AI (Large Language Models) to provide intelligent, context-aware content generation. The AI is integrated from the MVP phase to ensure high-quality, personalized outputs from day one.

### 1. Standard Unit Plan Generation (AI-Powered)

#### 1.1 Basic Unit Plan Creation
- **Input Parameters:**
  - Subject/Discipline (e.g., Mathematics, Language & Literature, Sciences, Arts, etc.)
  - IB Program Level (PYP, MYP, or DP)
  - Grade/Year Level
  - Unit Title
  - Duration (number of weeks/lessons)
  - Key Concepts and Related Concepts
  - Global Context (for MYP)
  - Approaches to Learning (ATL) Skills
  - Assessment Criteria
  - **Additional Information/Description** (optional): Free-text field for teachers to provide specific context, topics, technologies, or details they want to cover in the unit. For example:
    - Computer Science: Programming languages (Python, Java, etc.), specific topics (algorithms, data structures, web development)
    - Sciences: Specific experiments, equipment, or focus areas
    - Language & Literature: Specific texts, authors, or literary movements
    - Mathematics: Specific problem types, applications, or methodologies
    - This information helps AI generate more relevant and subject-specific content

#### 1.2 Generated Components
- **Unit Overview:**
  - Statement of Inquiry
  - Inquiry Questions (factual, conceptual, debatable)
  - Learning Objectives aligned with IB standards
  - Summative Assessment description
  - Formative Assessment opportunities

- **Lesson Plans:**
  - Sequential lesson breakdown
  - Learning activities and resources
  - Differentiation strategies
  - Assessment checkpoints
  - Reflection opportunities

- **Assignment Templates:**
  - Rubric-based assessment tasks
  - Criterion-specific assignments
  - Inquiry-based project outlines
  - Reflection prompts

#### 1.3 Description-Only Unit Creation (AI Autocomplete)
- **Goal:** Allow teachers to provide only a rich natural-language description of the unit, and let AI infer and fill IB-specific fields automatically.
- **Typical Inputs:**
  - IB Program (optional – AI can infer from description if not provided)
  - Grade/Year Level (optional but recommended)
  - Free-text Unit Description (what the teacher wants to teach, context, examples, tools, etc.)
- **AI-Inferred Outputs:**
  - Suggested Key Concept and Related Concepts
  - Suggested Global Context (for MYP) or relevant transdisciplinary theme (for PYP)
  - Suggested ATL skills (communication, research, social, self-management, thinking)
  - Draft Statement of Inquiry
  - Draft inquiry questions (factual, conceptual, debatable)
  - Initial learning objectives
  - Suggested assessment ideas (formative and summative)
- **Usage Example (Computer Science):**
  - Teacher provides description:
    - "Students will learn Python programming focusing on lists, dictionaries, simple games, and basic algorithms like searching and sorting. I want them to work in pairs and create a small project at the end."
  - AI infers:
    - Program/Level (e.g., MYP Year 4)
    - Global Context (e.g., Scientific and Technical Innovation)
    - Key/Related Concepts, ATL skills, and other IB fields

### 2. Special Needs Unit Plan Generation (AI-Powered)

#### 2.1 Student Profile Management
- **Profile Creation:**
  - Basic student information
  - Learning needs identification
  - Mental health conditions (autism, ADHD, dyslexia, anxiety, depression, etc.)
  - Strengths and interests
  - Preferred learning styles
  - Accommodation history
  - Support strategies that have worked previously

#### 2.2 Adaptive Planning Features
- **Condition-Specific Adaptations:**

  **For Autism Spectrum Disorder (ASD):**
  - Visual schedules and structured routines
  - Clear, explicit instructions
  - Reduced sensory overload considerations
  - Social skills integration opportunities
  - Special interests incorporation
  - Predictable transitions and warnings

  **For Dyslexia:**
  - Multi-modal instruction (visual, auditory, kinesthetic)
  - Reduced reading load with alternative formats
  - Assistive technology recommendations
  - Extended time accommodations
  - Alternative assessment methods
  - Phonological awareness support

  **For ADHD:**
  - Chunked instruction and tasks
  - Movement breaks and active learning
  - Clear, concise instructions
  - Frequent check-ins and feedback
  - Reduced distractions
  - Executive function support (organizers, checklists)

  **For Anxiety/Depression:**
  - Flexible deadlines and assessment options
  - Reduced pressure and stress considerations
  - Positive reinforcement strategies
  - Social-emotional learning integration
  - Mindfulness and self-regulation activities

#### 2.3 Personalized Assignment Generation
- Modified assignment instructions
- Alternative assessment formats
- Scaffolded learning materials
- Visual supports and graphic organizers
- Technology integration recommendations
- Collaboration strategies with support staff

#### 2.4 Existing Unit Plan Import (PDF)
- **Goal:** Allow teachers to upload existing IB unit plans (PDF) and automatically generate differentiated materials for special needs students.
- **Supported Inputs:**
  - Unit Plan PDF (exported from school LMS, IB planner, or Word/Google Docs)
  - One or more student profiles (conditions, strengths, needs)
- **Processing Steps:**
  - Backend extracts text and structure from PDF (including headings, tables, and key sections)
  - AI analyzes the extracted unit plan and identifies:
    - Unit objectives and content
    - Assessments and criteria
    - Learning activities
    - Implicit IB elements (concepts, contexts, ATL skills) where possible
- **AI-Generated Outputs for Special Students:**
  - Adapted unit overview (with accommodations and modifications)
  - Differentiated lesson activities (per condition and profile)
  - Modified assignments and assessment tasks
  - Suggested scaffolds, visuals, and supports
  - Condition-specific recommendations (e.g., for autism, ADHD, dyslexia)

### 3. IB Program-Specific Features

#### 3.1 PYP (Primary Years Programme) Support
- Transdisciplinary themes integration
- Learner profile attributes
- Action cycle (Choose, Act, Reflect)
- Exhibition planning support
- Play-based and inquiry-based learning activities

#### 3.2 MYP (Middle Years Programme) Support
- Global Contexts (Identities and Relationships, Orientation in Space and Time, etc.)
- Service as Action integration
- Personal Project planning
- Criterion-based assessment alignment
- Interdisciplinary unit planning

#### 3.3 DP (Diploma Programme) Support
- Subject-specific requirements (Group 1-6)
- Theory of Knowledge (TOK) connections
- Extended Essay planning
- Creativity, Activity, Service (CAS) integration
- Internal Assessment (IA) templates
- External assessment preparation

### 4. Resource Library & Templates

#### 4.1 Template Library
- Pre-built unit plan templates for common subjects
- Lesson plan templates aligned with IB frameworks
- Assessment rubrics (criterion-based)
- Reflection templates
- Parent communication templates

#### 4.2 Resource Bank
- IB curriculum documents reference
- Best practices database
- Differentiation strategy library
- Accommodation examples
- Case studies and examples

### 5. Collaboration & Sharing

- Share unit plans with colleagues
- Team planning features
- Student profile sharing (with privacy controls)
- Export to various formats (PDF, Word, Google Docs)
- Version control and revision history

### 6. Analytics & Reporting

- Unit plan completion tracking
- Student progress monitoring
- Accommodation effectiveness tracking
- Time-saving metrics
- Usage statistics

---

## Target Users

### Primary Users
- **IB Teachers:** PYP, MYP, and DP educators across all subject areas
- **Special Education Teachers:** Supporting students with diverse learning needs
- **Learning Support Coordinators:** Managing accommodations and modifications
- **Curriculum Coordinators:** Overseeing program implementation

### Secondary Users
- **School Administrators:** Monitoring program quality and compliance
- **Parents/Guardians:** Accessing information about their child's learning plan (view-only)
- **Students:** Accessing their personalized assignments and resources (optional feature)

---

## AI-Powered Features (MVP)

### Core AI Capabilities
The MVP will leverage Large Language Models (LLMs) to provide intelligent, context-aware content generation from day one.

#### 1. AI Unit Plan Generation
- **Natural Language Processing:**
  - Generate Statement of Inquiry from teacher inputs
  - Create inquiry questions (factual, conceptual, debatable) aligned with IB standards
  - Generate learning objectives based on subject, level, and concepts
  - Suggest appropriate ATL skills for the unit

- **Content Generation:**
  - Generate lesson plan sequences with appropriate activities
  - Create assessment descriptions and rubrics
  - Generate reflection prompts and inquiry-based activities
  - Suggest resources and materials

#### 2. AI-Powered Special Needs Adaptation
- **Intelligent Adaptation Engine:**
  - Analyze student profile and automatically adapt unit plans
  - Generate condition-specific accommodations and modifications
  - Create personalized assignment instructions
  - Suggest appropriate scaffolding and support strategies

- **Learning Style Optimization:**
  - Adapt content based on preferred learning styles
  - Generate multi-modal instruction suggestions
  - Create visual supports and graphic organizers
  - Recommend assistive technology integration

#### 3. AI Content Enhancement
- **Quality Assurance:**
  - Verify IB framework alignment
  - Check for appropriate differentiation strategies
  - Suggest improvements and enhancements
  - Ensure age-appropriate content

- **Personalization:**
  - Incorporate student interests into generated content
  - Adapt language complexity based on student needs
  - Generate culturally responsive content
  - Create engaging, relevant examples

### AI Implementation Strategy

#### Technology Stack Options
- **LLM APIs:**
  - OpenAI GPT-4/GPT-4 Turbo (recommended for MVP)
  - Anthropic Claude (alternative option)
  - Google Gemini (alternative option)
  - Azure OpenAI Service (for enterprise deployment)

- **Prompt Engineering:**
  - Structured prompts with IB framework context
  - Few-shot learning examples
  - Chain-of-thought prompting for complex tasks
  - Template-based prompt generation

- **Fine-tuning Considerations:**
  - Collect high-quality IB unit plan examples
  - Fine-tune model on IB-specific content (future enhancement)
  - Create custom embeddings for IB curriculum documents

#### AI Safety & Quality
- **Content Validation:**
  - Human-in-the-loop review process
  - Teacher approval before finalizing generated content
  - Quality checks for educational appropriateness
  - Bias detection and mitigation
  - Fact-checking against IB standards

- **Cost Management:**
  - Token optimization strategies
  - Caching frequently generated content
  - Rate limiting and usage monitoring
  - Efficient prompt design
  - Batch processing where possible

#### AI Prompt Strategy Examples

**Example 1: Statement of Inquiry Generation**
```
You are an expert IB MYP curriculum designer. Generate a Statement of Inquiry for:
- Subject: Mathematics
- Grade: 8
- Key Concept: Relationships
- Related Concepts: Patterns, Generalization
- Global Context: Identities and Relationships
- Unit Topic: Algebraic Expressions

The Statement of Inquiry should:
- Connect the key concept and related concepts
- Be age-appropriate for grade 8
- Be clear and concise
- Align with IB MYP standards
```

**Example 2: Special Needs Adaptation**
```
You are an expert in inclusive education. Adapt this unit plan for a student with:
- Condition: ADHD
- Grade: 7
- Strengths: Visual learning, hands-on activities
- Needs: Chunked tasks, movement breaks, clear structure

Original unit plan: [unit plan content]

Generate:
1. Modified unit plan with ADHD-specific accommodations
2. Chunked lesson structure
3. Movement break suggestions
4. Visual supports needed
5. Modified assignment instructions
```

**Example 3: Inquiry Questions Generation**
```
Generate three types of inquiry questions for an IB MYP unit:
- Factual question (what, when, where, who)
- Conceptual question (why, how)
- Debatable question (open-ended, multiple perspectives)

Context: [unit details]
Ensure questions are age-appropriate and align with IB inquiry-based learning.
```

---

## Technical Architecture Considerations

### Frontend
- Modern, responsive web application
- Accessible design (WCAG 2.1 compliance)
- Mobile-friendly interface
- Intuitive user experience
- Real-time AI generation feedback/loading states

### Backend
- Secure data storage for student profiles (privacy-compliant)
- **AI/ML Integration:**
  - LLM API integration layer
  - Prompt management system
  - Response caching and optimization
  - Content generation pipeline
- Template engine for document generation
- User authentication and authorization
- RESTful API for frontend communication

### AI Infrastructure
- **API Management:**
  - LLM API client with retry logic
  - Response streaming for better UX
  - Error handling and fallback strategies
  - Cost tracking and monitoring

- **Prompt Management:**
  - Centralized prompt templates
  - Dynamic prompt generation based on inputs
  - Version control for prompts

- **Content Processing:**
  - Text parsing and structuring
  - Format conversion (markdown, HTML, PDF)
  - Content validation and sanitization

### Data Management
- Student profile encryption
- Role-based access control
- Audit logging
- **AI Usage Tracking:**
  - Generation history
  - User feedback on AI outputs
  - Quality metrics
  - Cost per generation

### Integration Possibilities
- Learning Management Systems (LMS)
- Student Information Systems (SIS)
- Google Workspace / Microsoft 365
- IB curriculum databases
- **AI Service Providers:**
  - Direct API integration
  - Managed AI services
  - Custom model deployment (future)

---

## User Workflows

### Workflow 1: Standard Unit Plan Creation
1. Teacher selects subject, level, and grade
2. Enters unit details (title, duration, concepts)
3. Teacher optionally adds additional information/description (e.g., specific topics, technologies, languages, or focus areas)
4. System generates unit plan framework (AI uses additional information to create more relevant content)
5. Teacher reviews and customizes
6. Teacher generates lesson plans and assignments
7. Teacher saves and shares (optional)

### Workflow 2: Special Needs Unit Plan Creation
1. Teacher selects student profile or creates new one
2. System loads student's accommodations and needs
3. Teacher selects standard unit plan template
4. System automatically adapts unit plan based on student profile
5. Teacher reviews adaptations and makes adjustments
6. System generates personalized assignments
7. Teacher saves and shares with support team

### Workflow 3: Batch Assignment Generation
1. Teacher creates unit plan
2. Selects multiple students (mix of standard and special needs)
3. AI generates differentiated assignments for each student
4. Teacher reviews all assignments
5. Teacher distributes assignments to students

### Workflow 4: AI-Enhanced Unit Plan Creation (MVP)
1. Teacher enters basic unit information (subject, level, grade, title)
2. Teacher optionally provides additional information/description (e.g., for Computer Science: "Python programming, focusing on data structures and algorithms")
3. **AI generates initial framework:**
   - Suggests appropriate Key Concepts and Related Concepts
   - Generates Statement of Inquiry (incorporating additional information if provided)
   - Creates inquiry questions (factual, conceptual, debatable)
   - Suggests ATL skills
4. Teacher reviews and adjusts AI suggestions
5. **AI generates detailed components:**
   - Learning objectives aligned with IB standards (tailored to specific topics/languages mentioned)
   - Lesson sequence with activities (incorporating specific technologies or topics)
   - Assessment descriptions
   - Resources and materials suggestions (relevant to the additional information provided)
6. Teacher reviews, edits, and customizes
7. Teacher saves and can regenerate specific sections if needed

### Workflow 5: AI-Powered Special Needs Adaptation (MVP)
1. Teacher selects a student profile (or creates new)
2. Teacher selects or creates a standard unit plan
3. **AI analyzes student profile and unit plan:**
   - Identifies necessary accommodations
   - Determines appropriate modifications
   - Suggests personalized strategies
4. **AI generates adapted version:**
   - Modified unit plan with accommodations
   - Personalized lesson plans
   - Adapted assignment instructions
   - Scaffolded materials
   - Visual supports (if applicable)
5. Teacher reviews AI adaptations
6. Teacher can request AI to refine specific sections
7. Teacher finalizes and saves

### Workflow 6: Description-Only Unit Creation
1. Teacher selects IB program and (optionally) grade/year level.
2. Teacher enters only a free-text unit description (goals, content, tools, examples, constraints).
3. **AI analyzes the description and infers IB metadata:**
   - Suggests program-appropriate Key and Related Concepts.
   - Suggests Global Context (MYP) or transdisciplinary theme (PYP).
   - Suggests ATL skills and other IB elements.
4. **AI generates initial unit framework:**
   - Draft Statement of Inquiry.
   - Draft inquiry questions.
   - Draft learning objectives and assessment ideas.
5. Teacher reviews, accepts/rejects, or edits suggestions.
6. Teacher can proceed to full unit/lesson/assignment generation using the inferred IB fields.

### Workflow 7: PDF-Based Special Needs Generation
1. Teacher uploads an existing unit plan PDF.
2. System extracts text and structure from the PDF.
3. Teacher selects one or more student profiles.
4. **AI analyzes the original unit plan and student profiles:**
   - Identifies key learning goals, activities, and assessments.
   - Determines accommodation and modification needs per profile.
5. **AI generates outputs:**
   - Adapted unit overview for each selected student/group.
   - Differentiated lesson activities.
   - Modified assignments and assessment tasks.
   - Recommended supports (visuals, scaffolds, technology tools).
6. Teacher reviews, edits, and finalizes adapted plans and assignments.

---

## Special Considerations

### Privacy & Security
- HIPAA/FERPA compliance for student health information
- Secure storage of mental health conditions
- Parental consent management
- Data retention policies
- Encryption at rest and in transit

### Inclusivity
- Universal Design for Learning (UDL) principles
- Multiple representation options
- Multiple engagement options
- Multiple action and expression options
- Cultural sensitivity and responsiveness

### Professional Development
- Built-in guidance on IB frameworks
- Best practices recommendations
- Links to IB resources
- Community forum or knowledge base

---

## Future Enhancements

### Phase 2 Features (Post-MVP)
- Advanced AI capabilities:
  - Fine-tuned models on IB-specific content
  - Multi-modal AI (text, images, audio)
  - AI-powered resource recommendations
  - Intelligent content suggestions based on teacher history
- Machine learning for accommodation effectiveness prediction
- Integration with assessment platforms
- Student portfolio tracking
- AI-powered analytics and insights

### Phase 3 Features
- Mobile applications with AI features
- Offline AI capabilities (edge computing)
- Multi-language AI support
- Advanced analytics dashboard with AI insights
- Parent portal with AI-generated progress reports
- Voice-to-text AI for lesson planning
- AI-powered plagiarism and quality checking

---

## Success Metrics

- Time saved in unit planning (target: 50% reduction)
- Quality of generated plans (teacher satisfaction scores)
- Student engagement and achievement improvements
- Accommodation implementation rate
- User adoption and retention rates

---

## Ethical Considerations

- Ensuring generated plans maintain educational quality
- Avoiding over-reliance on automation
- Maintaining teacher professional judgment
- Respecting student privacy and dignity
- Avoiding bias in AI-generated content
- Ensuring accessibility for all users

---

## MVP AI Features Summary

The MVP will include AI-powered generation for the following core functionalities:

### Must-Have AI Features (MVP)
1. **Unit Plan Generation:**
   - Statement of Inquiry generation
   - Inquiry questions (all three types)
   - Learning objectives
   - Basic lesson sequences

2. **Special Needs Adaptation:**
   - Automatic accommodation suggestions
   - Unit plan modification based on student profiles
   - Personalized assignment generation

3. **Content Enhancement:**
   - IB framework alignment checking
   - Age-appropriate content validation
   - Differentiation strategy suggestions

### Nice-to-Have AI Features (Post-MVP)
- Resource recommendations
- Assessment rubric generation
- Parent communication templates
- Multi-language support
- Advanced analytics insights

---

## Development Phases

### Phase 1: MVP (Minimum Viable Product) - AI-Powered Core
**Timeline: 2-3 months**

#### Core Features
- **AI-Powered Unit Plan Generation:**
  - LLM integration (OpenAI GPT-4 or similar)
  - Unit plan generation for one IB program (MYP recommended)
  - Statement of Inquiry generation
  - Inquiry questions generation
  - Learning objectives generation
  - Basic lesson plan sequences

- **AI-Powered Special Needs Support:**
  - Student profile creation and management
  - AI-driven accommodation suggestions
  - Automatic unit plan adaptation based on student profiles
  - Personalized assignment generation

- **Essential Infrastructure:**
  - User authentication and authorization
  - Secure student profile storage
  - Basic template system
  - Export to PDF/Word
  - Core subject templates (3-5 subjects)

- **AI Implementation:**
  - Prompt engineering for IB content
  - Content generation pipeline
  - Teacher review and editing interface
  - Basic quality checks

#### Technical Stack (Recommended)
- **Frontend:** React.js
- **Backend:** Java/Spring
- **Database:** PostgreSQL
- **AI:** OpenAI API or Anthropic Claude API
- **Authentication:** User implemented

### Phase 2: Enhanced Features
**Timeline: 3-4 months**

- All three IB programs (PYP, MYP, DP)
- Advanced AI capabilities:
  - Fine-tuned prompts for each IB program
  - Multi-step generation workflows
  - Context-aware content generation
- Advanced special needs support
- Resource library with AI-powered search
- Collaboration features
- Enhanced AI quality and validation
- User feedback loop for AI improvement

### Phase 3: Advanced Features
**Timeline: 4-6 months**

- **Advanced AI Features:**
  - Custom fine-tuned models
  - Machine learning for accommodation effectiveness
  - Predictive analytics for student success
  - Natural language understanding for inquiry questions
- Analytics and reporting dashboard
- Mobile applications
- Third-party integrations (LMS, SIS)
- Advanced caching and optimization
- Multi-language support

---

## Conclusion

Teacher Helper aims to revolutionize IB education planning by combining the rigor of IB frameworks with personalized, inclusive approaches that meet the diverse needs of all learners. By automating routine tasks and providing intelligent support, educators can focus more on teaching and student relationships while ensuring every student receives appropriate, high-quality instruction.

