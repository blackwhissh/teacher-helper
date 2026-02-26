# PDF section mapping: how to tell the parser where to parse what

When you upload a unit plan PDF, the backend detects section headings and maps their content to the unit plan fields (Overview, Objectives, Activities, Assessments, Resources). You can **configure exactly which headings map to which field** so that your specific document layout is parsed correctly.

## 1. Configure in `application.yml`

Uncomment and edit the `unit-plan.pdf.section-mapping` block in `src/main/resources/application.yml`:

```yaml
unit-plan:
  pdf:
    section-mapping:
      overview:   ["Overview", "Introduction", "Unit summary", "Key concepts"]
      objectives: ["Learning objectives", "Objectives", "Outcomes", "Aims"]
      activities: ["Activities", "Content", "Learning activities"]
      assessments: ["Assessment", "Evaluation", "Summative assessment", "Formative assessment"]
      resources:   ["Resources", "Materials", "References", "Bibliography"]
```

- **Field names** are fixed: `overview`, `objectives`, `activities`, `assessments`, `resources`.
- **Each list** is the set of heading texts that should be treated as that section. The parser looks for these as **whole lines** in the PDF (case-insensitive).
- **Numbering** at the start of a line is allowed: e.g. `"1. Overview"`, `"2) Objectives"` will still match if you have `"Overview"` and `"Objectives"` in the lists.

### Example for “Designing Digital Solutions”

If your PDF uses headings like “Designing digital solutions”, “Learning focus”, “Content”, add them to the right field:

```yaml
unit-plan:
  pdf:
    section-mapping:
      overview:   ["Overview", "Introduction", "Designing digital solutions", "Key concepts"]
      objectives: ["Learning objectives", "Objectives", "Learning focus", "Outcomes"]
      activities: ["Activities", "Content", "Learning activities", "Suggested learning"]
      assessments: ["Assessment", "Evaluation", "Summative", "Formative assessment"]
      resources:   ["Resources", "Materials", "References"]
```

Restart the application after changing the config.

## 2. Custom regex (advanced)

If a heading doesn’t match as a literal (e.g. it has a special format), you can use a **regex** by prefixing the value with `regex:`:

```yaml
overview: ["Overview", "regex:^\\d+\\.\\s*Unit\\s+[Oo]verview\\s*$"]
```

The rest of the string is a **Java regular expression**. It is applied in multiline mode, case-insensitive unless you specify otherwise in the regex.

## 3. How the parser uses this

1. All text from the PDF is extracted and normalized.
2. The parser scans for lines that match any of the configured headings (or regexes) for each field.
3. When a match is found, the **content between that heading and the next matched heading** is assigned to the corresponding field.
4. Text before the first matched heading is used to derive the **title** and, if no “overview” section is found, as **overview** content.

So: **you define the heading texts (or regex) per field; the parser uses them to split the document and fill Overview, Objectives, Activities, Assessments, and Resources.**
