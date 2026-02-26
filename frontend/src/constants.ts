/**
 * Program options matching unit plan parsing (e.g. PDF footer "IB MYP") and manual entry.
 * Used for student profile and unit plans so filter "same program" works reliably.
 */
export const PROGRAM_OPTIONS = ['IB MYP', 'IB PYP', 'IB DP', 'Standard'] as const
export type ProgramOption = (typeof PROGRAM_OPTIONS)[number]

/**
 * Grade/Year options matching parsed format "Year 4" or "Year 4, Year 5".
 * Single selection for student profile; units may have comma-separated years.
 */
export const GRADE_YEAR_OPTIONS = [
  'Year 1',
  'Year 2',
  'Year 3',
  'Year 4',
  'Year 5',
  'Year 6',
  'Year 7',
  'Year 8',
  'Year 9',
  'Year 10',
  'Year 11',
  'Year 12',
] as const
export type GradeYearOption = (typeof GRADE_YEAR_OPTIONS)[number]

export function isProgramOption(value: string): value is ProgramOption {
  return PROGRAM_OPTIONS.includes(value as ProgramOption)
}

export function isGradeYearOption(value: string): value is GradeYearOption {
  return GRADE_YEAR_OPTIONS.includes(value as GradeYearOption)
}

/** Split unit grade/year string "Year 4, Year 5" into ["Year 4", "Year 5"] (trimmed). */
export function parseUnitGradeYears(gradeYear: string): string[] {
  if (!gradeYear || !gradeYear.trim()) return []
  return gradeYear.split(',').map((s) => s.trim()).filter(Boolean)
}

/** Check if student grade/year matches unit (unit can be "Year 4, Year 5"). */
export function gradeYearMatches(studentGradeYear: string, unitGradeYear: string): boolean {
  const student = (studentGradeYear ?? '').trim()
  const unitYears = parseUnitGradeYears(unitGradeYear ?? '')
  if (!student || unitYears.length === 0) return false
  return unitYears.some((y) => y === student)
}

/**
 * Primary condition / diagnosis options (multi-select).
 * Stored as comma-separated; values chosen to work with backend condition-specific guidelines
 * (e.g. contains "ADHD", "AUTISM", "DYSLEXIA").
 */
export const PRIMARY_CONDITION_OPTIONS = [
  'Autism (ASD)',
  'ADHD',
  'Dyslexia',
  'Sensory processing difficulties',
  'Executive function difficulties',
  'Speech and language needs',
  'Developmental coordination (DCD)',
] as const
export type PrimaryConditionOption = (typeof PRIMARY_CONDITION_OPTIONS)[number]

/** Parse stored primaryCondition "A, B, C" into array of strings. */
export function parsePrimaryConditions(value: string): string[] {
  if (!value || !value.trim()) return []
  return value.split(',').map((s) => s.trim()).filter(Boolean)
}

/** Join selected conditions for storage. */
export function joinPrimaryConditions(selected: string[]): string {
  return selected.filter(Boolean).join(', ')
}
