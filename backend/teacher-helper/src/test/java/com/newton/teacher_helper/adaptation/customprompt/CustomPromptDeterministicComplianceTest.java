package com.newton.teacher_helper.adaptation.customprompt;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the deterministic part of the custom-prompt hard gate (no LLM calls).
 * Use these to regression-test gate rules when tuning heuristics.
 */
class CustomPromptDeterministicComplianceTest {

    @Test
    void enMode_cleanTeacherContent_hasNoIssues() {
        String text = "1. Read the paragraph.\n2. Circle two key words.\n3. Match each word to a picture.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(text, "EN");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void enMode_detectsGreetingAtStart() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("Greetings\n\nStep 1: Do X.", "EN");
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("greeting")));
    }

    @Test
    void enMode_detectsCodeFence() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("```\nfoo\n```", "EN");
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("code fences")));
    }

    @Test
    void enMode_detectsAsAnAi() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("As an AI, here is the adaptation.", "EN");
        assertFalse(issues.isEmpty());
    }

    @Test
    void kaMode_georgianTextPassesRatio() {
        String text = "დავალება:\n1) წაიკითხეთ ტექსტი.\n2) მონიშნეთ მთავარი იდეა.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(text, "KA");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void kaMode_detectsEnglishOnlyOutput() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("Only English words here for the student.", "KA");
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("Georgian")));
    }

    @Test
    void sanitizeForGate_stripsAsterisks() {
        String out = CustomPromptDeterministicCompliance.sanitizeForGate("**Bold** title", "EN");
        assertFalse(out.contains("*"));
    }

    @Test
    void mixedMode_doesNotApplyStrictLanguageRatioChecks() {
        String text = "Use short steps and examples.\n1) წაიკითხეთ ტექსტი.\n2) Match with images.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(text, "MIXED");
        assertTrue(issues.stream().noneMatch(s -> s.message().contains("English mode") || s.message().contains("Georgian mode")));
    }

    @Test
    void detectsUnresolvedPlaceholders() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(
                "1. Give [student name] a checklist for reading task.",
                "EN"
        );
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("placeholder")));
    }

    @Test
    void wrapperOnlyAfterSanitize_isRejectedAsTooShort() {
        String sanitized = CustomPromptDeterministicCompliance.sanitizeForGate("Hi teacher", "EN");
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(sanitized, "EN");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("too short")));
    }

    @Test
    void pointOfViewMismatch_georgianFirstToThird_isDetected() {
        String material = "მე შევირბინე შინ. ვიგდე ახალუხის ჯიბეში ცხელი მჭადის კოკორი.";
        String candidate = "აკაკი შინ შევიდა. მან ჯიბეში ცხელი მჭადი ჩაიდო.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.stream().anyMatch(s -> s.message().toLowerCase().contains("point-of-view mismatch")));
    }

    @Test
    void pointOfViewSame_georgianFirstPerson_hasNoIssue() {
        String material = "მე შევირბინე შინ და ჯიბეში მჭადი ჩავიდე.";
        String candidate = "მე სახლში შევედი და მჭადის კოკორი ჯიბეში ჩავიდე.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewMismatch_englishSecondToThird_isDetected() {
        String material = "You read the text and you underline two key words.";
        String candidate = "He reads the text and underlines two key words.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "EN");
        assertTrue(issues.stream().anyMatch(s -> s.message().toLowerCase().contains("point-of-view mismatch")));
    }

    @Test
    void pointOfView_roleNounsOnly_doNotTriggerMismatch() {
        String material = "You read the text and then you identify the main idea.";
        String candidate = "The student reads the text and identifies the main idea.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "EN");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewSame_englishFirstWithContractions_hasNoIssue() {
        String material = "I'm reading and I've already found the main idea.";
        String candidate = "I'd summarize it and I'll write my answer next.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "EN");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewMismatch_georgianSecondToFirst_isDetected() {
        String material = "შენ წაიკითხე ტექსტი და შენს რვეულში პასუხი დაწერე.";
        String candidate = "მე წავიკითხე ტექსტი და ჩემს რვეულში პასუხი დავწერე.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.stream().anyMatch(s -> s.message().toLowerCase().contains("point-of-view mismatch")));
    }

    @Test
    void pointOfViewSame_georgianThirdPerson_hasNoIssue() {
        String material = "ის კლასში შევიდა და მან სავარჯიშო შეასრულა.";
        String candidate = "ისინი დაბრუნდნენ და მათ დავალება შეასრულეს.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewCheck_neutralIntroBeforeHeading_doesNotCauseFalsePositive() {
        // Source is first-person; introduction is neutral/third-person; main text is first-person.
        // The neutral intro must NOT cause a POV mismatch.
        String material = "მე შევირბინე შინ. ვიგდე ახალუხის ჯიბეში ცხელი მჭადის კოკორი.";
        String candidate = "ეს არის აკაკი წერეთლის მოთხრობა. ის ამბობს, თუ რა მოხდა სკოლაში.\n\n"
                + "### ამბის დასაწყისი\n\n"
                + "მე შინ გავიქეცი. ჯიბეში მჭადი ჩავიდე. კლასში დავბრუნდი.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.isEmpty(), "Neutral intro before heading must not trigger POV mismatch: " + issues);
    }

    @Test
    void pointOfViewCheck_secondPersonMainText_isFlaggedEvenWithNeutralIntro() {
        // Source is first-person; main text (after heading) is second-person — must flag.
        String material = "მე შევირბინე შინ. ვიგდე ახალუხის ჯიბეში ცხელი მჭადის კოკორი.";
        String candidate = "ეს არის მოთხრობა. ის სკოლის შესახებ არის.\n\n"
                + "### ამბი\n\n"
                + "შენ სახლში გაიქეცი. შენ ჯიბეში მჭადი ჩაიდე. შენ კლასში დაბრუნდი.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("point-of-view mismatch")),
                "Second-person main text after heading must still be flagged");
    }

    @Test
    void stripIntroductionBeforeFirstHeading_noHeading_returnsOriginal() {
        String text = "Some intro text without any heading.\nMore intro.";
        assertEquals(text, CustomPromptDeterministicCompliance.stripIntroductionBeforeFirstHeading(text));
    }

    @Test
    void stripIntroductionBeforeFirstHeading_withHeading_dropsBeforeHeading() {
        String text = "Intro sentence.\n\n### Section One\n\nMain content here.";
        String result = CustomPromptDeterministicCompliance.stripIntroductionBeforeFirstHeading(text);
        assertTrue(result.startsWith("### Section One"), "Result should start at heading, got: " + result);
        assertFalse(result.contains("Intro sentence."), "Intro should be stripped");
    }

    @Test
    void chipSpecific_nullId_returnsEmpty() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues("raw", "sanitized", null);
        assertTrue(issues.isEmpty());
    }

    @Test
    void chipSpecific_dyslexia_flagsProseConvertedToList() {
        // No markdown # lines — those are rejected separately by dyslexiaNoInventedHeadings.
        String sanitized = "1. სწავლა რომ გათავდა, დაგვასვენეს.\n"
                + "2. დილით არაფერი მქონდა ნაჭამი.\n"
                + "3. შინ შევირბინე.\n"
                + "4. ცხელი მჭადი ჩავიდე ჯიბეში.\n"
                + "5. **კლასისკენ** გავიქეცი.\n"
                + "6. ინსპექტორი შემოვიდა.\n"
                + "7. **მუხლები** ამიკანკალდა.\n"
                + "8. ის ძალიან **მკაცრი** იყო.\n";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "dyslexiaAdaptation");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("numbered list")), issues::toString);
    }

    @Test
    void chipSpecific_dyslexia_flagsMarkdownHeading() {
        String sanitized = "### Section\n\n**მე** შინ გავიდი. **მჭადი** ჯიბეში მქონდა. **სახლი** ახლოს იყო.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "dyslexiaAdaptation");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("markdown headings")), issues::toString);
    }

    @Test
    void chipSpecific_dyslexia_flagsGeorgianChapterLabel() {
        String sanitized = "თავი 1\n\n**მე** შინ გავიდი. **მჭადი** ჯიბეში მქონდა. **კლასი** ახლოს იყო.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "dyslexiaAdaptation");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("chapter/section labels")), issues::toString);
    }

    @Test
    void chipSpecific_dyslexia_prosePassesListCheck() {
        String sanitized = "**აკაკი** სახლში გავიდა.\n\nის ჩქარა მიდიოდა.\n\n**ინსპექტორი** შემოვიდა. **მუხლები** ამიკანკალდა.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "dyslexiaAdaptation");
        assertTrue(issues.stream().noneMatch(s -> s.message().contains("numbered list")), issues::toString);
    }

    @Test
    void isProseConvertedToList_shortTextUnder5Lines_notFlagged() {
        String text = "1. Step one.\n2. Step two.\n3. Step three.";
        assertFalse(CustomPromptDeterministicCompliance.isProseConvertedToList(text));
    }

    @Test
    void chipSpecific_dyslexia_flagsTooFewBoldRuns() {
        String raw = "This is a paragraph with **one** bold run only. Short sentences.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(raw, raw, "dyslexiaAdaptation");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("bold segments")));
    }

    @Test
    void chipSpecific_dyslexia_passesWithEnoughBold() {
        String raw = "**Akaki** went home. **Home** was warm. He ate **bread** and smiled.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(raw, raw, "dyslexiaAdaptation");
        assertTrue(issues.stream().noneMatch(s -> s.message().contains("bold segments")), issues::toString);
    }

    @Test
    void chipSpecific_dyslexiaExpository_flagsPlainSectionTitle() {
        String raw = """
                Primary Memory Types
                RAM holds data. ROM stores BIOS.
                **ROM**
                ROM is non-volatile.
                """;
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(
                raw, raw, "dyslexiaAdaptation", "EXPOSITORY");
        assertTrue(
                issues.stream().anyMatch(s -> s.message().contains("mini-headings") || s.message().contains("bold segments")),
                issues::toString
        );
    }

    @Test
    void expositoryMinBoldRuns_scalesWithLength() {
        assertEquals(6, CustomPromptDeterministicCompliance.expositoryMinBoldRuns("short\n"));
        String medium = "line\n".repeat(20);
        assertEquals(10, CustomPromptDeterministicCompliance.expositoryMinBoldRuns(medium));
    }

    @Test
    void chipSpecific_dyslexiaExpository_passesWithBoldHeadingsAndTerms() {
        String raw = """
                **Primary memory types**
                **RAM** holds running programs. **RAM** is **volatile**.

                **ROM**
                **ROM** stores **BIOS** instructions. **ROM** is **non-volatile**.

                **Cache memory**
                **L1**, **L2**, and **L3** **cache** speed up the **CPU**. A **cache hit** is fast. A **cache miss** is slower.
                """;
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(
                raw, raw, "dyslexiaAdaptation", "EXPOSITORY");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void chipSpecific_stepByStep_flagsWrongStepCount() {
        String sanitized = "1. Open your book.\n2. Read the paragraph.\n3. Circle two words.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "stepByStep");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("numbered steps")));
    }

    @Test
    void chipSpecific_stepByStep_passesWithCorrectCountAndChecks() {
        String sanitized = "1. Open your book.\n2. Read the paragraph.\n3. Circle two words.\n4. Write them.\n"
                + "✓ Check: you have circled two words.\n"
                + "5. Ask your teacher.\n6. Match the words.\n7. Write a sentence.\n8. Read your sentence.\n"
                + "✓ Check: your sentence makes sense.\n"
                + "9. Close your book.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "stepByStep");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void chipSpecific_alternativeAssessment_missingMarker_isFlagged() {
        String sanitized = "[WHAT IS MEASURED]\nMain idea.\n[ITEMS]\n1. Draw the idea.\n[ACCESS NOTES]\nOral response allowed.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "alternativeAssessment");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("[SUCCESS CRITERIA]")));
    }

    @Test
    void chipSpecific_alternativeAssessment_allMarkersInOrder_passes() {
        String sanitized = "[WHAT IS MEASURED]\nMain idea.\n[ITEMS]\n1. Draw it.\n[ACCESS NOTES]\nExtended time.\n[SUCCESS CRITERIA]\nI can explain the main idea.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "alternativeAssessment");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void chipSpecific_guidedQuestions_missingFormatLabels_isFlagged() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 9; i++) {
            sb.append(i).append(". Who did it?\n");
        }
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sb.toString(), sb.toString(), "guidedQuestions");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("format label")));
    }

    @Test
    void chipSpecific_guidedQuestions_correctFormatPasses() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 9; i++) {
            sb.append(i).append(". (circle one) Who did it?\n");
        }
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sb.toString(), sb.toString(), "guidedQuestions");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void chipSpecific_vocabularyGlossary_acceptsPipedRows() {
        String sanitized = "**analyse** | to examine closely | She analysed the story.\n"
                + "**contrast** | to show differences | He contrasted the two poems.\n"
                + "**significant** | very important | The change was significant.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "vocabularyGlossary");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void chipSpecific_vocabularyGlossary_longProseIsFlagged() {
        String sanitized = "This is a long narrative paragraph explaining the vocabulary in a flowing way without any tabular format, "
                + "and the paragraph just keeps going and going with details and context and additional discussion and further explanation "
                + "to show the learner how each word fits into the reading passage they are studying today without using rows or tables.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.chipSpecificIssues(sanitized, sanitized, "vocabularyGlossary");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("prose paragraph")), issues::toString);
    }
}
