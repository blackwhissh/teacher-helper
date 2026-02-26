# PDF Section Mapping for "Designing Digital Solutions"

## Analysis Summary

I analyzed the PDF structure and identified the following section headings that map to unit plan fields:

### Document Structure Found:

1. **Title**: "Designing Digital Solutions"
2. **Summary** (page 1) - Overview section
3. **Key Concepts** / **Related Concepts** - Overview
4. **Statement of Inquiry** - Overview
5. **Why This Theme Matters?** - Overview
6. **Aims** - Objectives
7. **MYP subject group objective(s)** with subsections:
   - A: Inquiring and analysing
   - B: Developing ideas
   - C: Creating the solution
   - D: Evaluating
8. **Inquiry Questions** (Factual, Conceptual, Debatable) - Objectives
9. **Unit Research Theme** - Activities
10. **ATL Skills** (Approaches to Learning) - Activities
11. Numbered activities like "1. Analyze 2-3 existing productivity apps" - Activities (content between sections)

### Mapping Applied

The `application.yml` has been configured with these exact headings:

- **Overview**: Summary, Statement of Inquiry, Key Concepts, Related Concepts, Why This Theme Matters, Global Context
- **Objectives**: Aims, MYP subject group objective(s), Inquiry Questions, Curriculum, and the A/B/C/D objective subsections
- **Activities**: Unit Research Theme, ATL Skills, and content between these sections (including numbered activity lists)
- **Assessments**: D: Evaluating, Evaluating, Assessment, Evaluation criteria
- **Resources**: Resources, Materials, References, Bibliography (may appear later in the document)

### How It Works

When you upload "Designing Digital Solutions.pdf":

1. The parser extracts all text from the PDF
2. It scans for lines matching the configured headings (case-insensitive)
3. Content between matched headings is assigned to the corresponding field:
   - Text from "Summary" to "Key Concepts" → **Overview**
   - Text from "Aims" to "MYP subject group objective(s)" and "Inquiry Questions" → **Objectives**
   - Text from "Unit Research Theme" to "ATL Skills" and numbered activities → **Activities**
   - Text under "D: Evaluating" → **Assessments**
   - Text under "Resources" (if found) → **Resources**

### Testing

After restarting the application, upload the PDF again. The parser should now correctly identify and populate:
- **Title**: "Designing Digital Solutions" (from preamble or filename)
- **Overview**: Summary, Statement of Inquiry, Key Concepts, etc.
- **Objectives**: Aims, MYP objectives A/B/C/D, Inquiry Questions
- **Activities**: Unit Research Theme content, ATL Skills, numbered activity lists
- **Assessments**: D: Evaluating section content
- **Resources**: Any resources section found

### Refinement

If some sections are still not captured correctly, you can:
1. Check the "Raw text preview" in the upload response to see what was extracted
2. Add more specific headings to the lists in `application.yml`
3. Use regex patterns (prefix with `regex:`) for complex heading formats
