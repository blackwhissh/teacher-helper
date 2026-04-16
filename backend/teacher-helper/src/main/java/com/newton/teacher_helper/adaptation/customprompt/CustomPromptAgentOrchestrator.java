package com.newton.teacher_helper.adaptation.customprompt;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptVerificationReport;
import com.newton.teacher_helper.adaptation.AdaptationDtos.VerificationAttemptDiagnostic;
import com.newton.teacher_helper.adaptation.AdaptationDtos.VerificationFinalFailureType;
import com.newton.teacher_helper.student.StudentProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vertexai.gemini.VertexAiGeminiChatOptions;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hard-gated "generate + judge + revise + re-check" loop for Custom Prompts.
 * <p>
 * Goal: return only teacher-ready output that complies with the prompt constraints.
 */
@Service
public class CustomPromptAgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(CustomPromptAgentOrchestrator.class);

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final boolean strictV2Enabled;

    public CustomPromptAgentOrchestrator(
            ChatClient.Builder chatClientBuilder,
            ObjectMapper objectMapper,
            @Value("${app.adaptation.custom-prompt.strict-v2-enabled:true}") boolean strictV2Enabled
    ) {
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.strictV2Enabled = strictV2Enabled;
    }

    public record HardGateResult(String generatedContent,
                                   String errorMessage,
                                   CustomPromptVerificationReport verificationReport) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record JudgeResult(
            boolean passed,
            List<String> judgeIssues,
            List<String> missingDimensions,
            String lastFeedback,
            List<JudgeIssueDetail> categorizedIssues
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record JudgeIssueDetail(
            String category,
            String detail
    ) {
    }

    public HardGateResult generateWithHardGate(
            StudentProfile profile,
            String preferredLanguageNormalized,
            String creativityMode,
            String material,
            String taskPrompt,
            String userPrompt,
            String generationSystemPrompt,
            String correlationId,
            int maxRetries
    ) {
        // maxRetries=3 => up to 4 attempts (1 generate + 3 revise cycles).
        int maxAttempts = maxRetries + 1;

        String candidate = null;
        List<String> deterministicIssues = List.of();
        List<String> judgeIssues = List.of();
        List<String> missingDimensions = List.of();
        List<PromptComplianceIssue> deterministicTaggedIssues = List.of();
        List<PromptComplianceIssue> judgeTaggedIssues = List.of();
        String lastFeedback = null;
        List<VerificationAttemptDiagnostic> attemptDiagnostics = new ArrayList<>();
        Map<PromptFailureCategory, Integer> categoryCounts = new EnumMap<>(PromptFailureCategory.class);
        int deterministicFailureCount = 0;
        int judgeFailureCount = 0;
        VerificationFinalFailureType finalFailureType = VerificationFinalFailureType.NONE;

        String generationSeed = userPrompt;
        boolean lastFailureDeterministicOnly = false;

        VertexAiGeminiChatOptions generationOptions = generationOptionsForMode(creativityMode);
        for (int attemptIndex = 0; attemptIndex < maxAttempts; attemptIndex++) {
            int attemptNumber = attemptIndex + 1;
            try {
                Instant generationStart = Instant.now();
                if (attemptIndex == 0 || lastFailureDeterministicOnly) {
                    String generationUserPrompt = generationSeed;
                    if (lastFailureDeterministicOnly) {
                        generationUserPrompt = generationSeed + "\n\nFix required before answering:\n"
                                + "- Previous attempt failed deterministic constraints: " + joinIssues(deterministicIssues) + ".\n"
                                + "- Output teacher-facing content only. No greetings, sign-offs, meta commentary, markdown code fences.\n";
                    }
                    candidate = generateCandidate(generationSystemPrompt, generationUserPrompt, generationOptions);
                } else {
                    String revisedPrompt = rewriteCandidate(
                            generationSystemPrompt,
                            candidate,
                            preferredLanguageNormalized,
                            material,
                            taskPrompt,
                            userPrompt,
                            judgeIssues,
                            missingDimensions,
                            lastFeedback,
                            generationOptions
                    );
                    candidate = revisedPrompt;
                }
                log.info("customPrompt.phase correlationId={} attempt={} phase={} durationMs={}",
                        safeString(correlationId), attemptNumber, "generateOrRevise", elapsedMs(generationStart));

                String sanitizedCandidate = CustomPromptDeterministicCompliance.sanitizeForGate(candidate, preferredLanguageNormalized);

                deterministicTaggedIssues = CustomPromptDeterministicCompliance.issues(sanitizedCandidate, preferredLanguageNormalized);
                deterministicTaggedIssues.addAll(
                        CustomPromptDeterministicCompliance.pointOfViewIssues(material, sanitizedCandidate, preferredLanguageNormalized)
                );
                deterministicIssues = CustomPromptDeterministicCompliance.toMessages(deterministicTaggedIssues);
                if (!deterministicIssues.isEmpty()) {
                    deterministicFailureCount++;
                    finalFailureType = VerificationFinalFailureType.DETERMINISTIC;
                    mergeCategoryCounts(categoryCounts, deterministicTaggedIssues);
                    attemptDiagnostics.add(new VerificationAttemptDiagnostic(
                            attemptNumber,
                            "deterministic",
                            false,
                            uniqueCategories(deterministicTaggedIssues)
                    ));
                    judgeIssues = List.of("Deterministic compliance failed");
                    missingDimensions = deterministicIssues;
                    lastFeedback = "Deterministic compliance failed; forbidden formatting or language constraint detected.";
                    lastFailureDeterministicOnly = true;
                    log.warn(
                            "customPrompt.deterministicFailure correlationId={} attempt={} preferredLanguage={} issues={}",
                            safeString(correlationId),
                            attemptNumber,
                            safeString(preferredLanguageNormalized),
                            joinIssues(deterministicIssues)
                    );
                    log.info("customPrompt.attempt correlationId={} attempt={} passed={} deterministicIssues={} judgeIssues={}",
                            safeString(correlationId), attemptNumber, false, deterministicIssues.size(), 0);
                    continue;
                }
                lastFailureDeterministicOnly = false;

                Instant judgeStart = Instant.now();
                JudgeResult judgeResult = runJudge(
                        sanitizedCandidate,
                        preferredLanguageNormalized,
                        material,
                        taskPrompt,
                        userPrompt,
                        profile
                );
                judgeResult = normalizeJudgeResult(judgeResult);
                log.info("customPrompt.phase correlationId={} attempt={} phase={} durationMs={}",
                        safeString(correlationId), attemptNumber, "judge", elapsedMs(judgeStart));

                judgeIssues = judgeResult.judgeIssues != null ? judgeResult.judgeIssues : List.of();
                missingDimensions = judgeResult.missingDimensions != null ? judgeResult.missingDimensions : List.of();
                lastFeedback = judgeResult.lastFeedback;
                judgeTaggedIssues = normalizeJudgeIssues(judgeResult);
                mergeCategoryCounts(categoryCounts, judgeTaggedIssues);
                if (!judgeResult.passed()) {
                    judgeFailureCount++;
                    finalFailureType = judgeTaggedIssues.stream()
                            .anyMatch(i -> i.category() == PromptFailureCategory.JSON_PROTOCOL)
                            ? VerificationFinalFailureType.JSON_PROTOCOL
                            : VerificationFinalFailureType.JUDGE;
                }
                attemptDiagnostics.add(new VerificationAttemptDiagnostic(
                        attemptNumber,
                        "judge",
                        judgeResult.passed(),
                        uniqueCategories(judgeTaggedIssues)
                ));
                log.info("customPrompt.attempt correlationId={} attempt={} passed={} deterministicIssues={} judgeIssues={}",
                        safeString(correlationId), attemptNumber, judgeResult.passed(), deterministicIssues.size(), judgeIssues.size());

                if (judgeResult.passed) {
                    CustomPromptVerificationReport report = new CustomPromptVerificationReport(
                            attemptNumber,
                            true,
                            deterministicIssues,
                            judgeIssues,
                            missingDimensions,
                            lastFeedback,
                            attemptDiagnostics,
                            categoryCounts,
                            topCategories(categoryCounts),
                            VerificationFinalFailureType.NONE,
                            deterministicFailureCount,
                            judgeFailureCount
                    );
                    return new HardGateResult(sanitizedCandidate, null, report);
                }

                if (attemptIndex == maxAttempts - 1) {
                    CustomPromptVerificationReport report = new CustomPromptVerificationReport(
                            attemptNumber,
                            false,
                            deterministicIssues,
                            judgeIssues,
                            missingDimensions,
                            lastFeedback,
                            attemptDiagnostics,
                            categoryCounts,
                            topCategories(categoryCounts),
                            finalFailureType,
                            deterministicFailureCount,
                            judgeFailureCount
                    );
                    return new HardGateResult(null,
                            "Agent hard-gate failed after " + attemptNumber + " attempts.",
                            report);
                }
            } catch (Exception ex) {
                log.warn("Custom prompt hard-gate failed mid-loop (attempt={})", attemptIndex + 1, ex);
                if (attemptIndex == maxAttempts - 1) {
                    List<PromptComplianceIssue> protocolIssue = List.of(PromptComplianceIssue.of(
                            PromptFailureCategory.JSON_PROTOCOL,
                            ex.getClass().getSimpleName() + ": " + safeString(ex.getMessage())
                    ));
                    mergeCategoryCounts(categoryCounts, protocolIssue);
                    attemptDiagnostics.add(new VerificationAttemptDiagnostic(
                            attemptNumber,
                            "exception",
                            false,
                            uniqueCategories(protocolIssue)
                    ));
                    CustomPromptVerificationReport report = new CustomPromptVerificationReport(
                            attemptNumber,
                            false,
                            deterministicIssues,
                            judgeIssues,
                            missingDimensions,
                            ex.getClass().getSimpleName() + ": " + safeString(ex.getMessage()),
                            attemptDiagnostics,
                            categoryCounts,
                            topCategories(categoryCounts),
                            VerificationFinalFailureType.UNKNOWN,
                            deterministicFailureCount,
                            judgeFailureCount
                    );
                    return new HardGateResult(null,
                            "Agent hard-gate encountered an error: " + safeString(ex.getMessage()),
                            report);
                }
                candidate = null;
            }
        }

        CustomPromptVerificationReport report = new CustomPromptVerificationReport(
                maxAttempts,
                false,
                deterministicIssues,
                judgeIssues,
                missingDimensions,
                lastFeedback,
                attemptDiagnostics,
                categoryCounts,
                topCategories(categoryCounts),
                finalFailureType,
                deterministicFailureCount,
                judgeFailureCount
        );
        return new HardGateResult(null, "Agent hard-gate failed.", report);
    }

    private String generateCandidate(String systemPrompt, String userPrompt, VertexAiGeminiChatOptions options) {
        return chatClient
                .prompt()
                .options(options)
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();
    }

    private String rewriteCandidate(
            String systemPromptForGeneration,
            String priorCandidate,
            String preferredLanguageNormalized,
            String material,
            String taskPrompt,
            String fullUserPrompt,
            List<String> judgeIssues,
            List<String> missingDimensions,
            String lastFeedback,
            VertexAiGeminiChatOptions options
    ) {
        // Revision agent: rewrite only, do not add wrappers or commentary.
        String revisionSystem = """
                You are a revision agent for an inclusive education teacher assistant.
                Follow all generation constraints exactly:
                %s
                You MUST output ONLY the revised teacher-facing content.
                Do NOT add greetings, sign-offs, meta commentary, or extra explanations.
                Output must satisfy the same prompt constraints as the original generation.
                Preserve strict adherence to the teacher task: every requested element, format, and scope.
                """.formatted(safeString(systemPromptForGeneration));

        String revisionUser = """
                PreferredLanguageNormalized: %s

                OriginalFullPromptContext (teacher-facing requirements):
                %s

                TeacherProvidedMaterial:
                %s

                TeacherTaskPrompt:
                %s

                PriorCandidate (that failed verification):
                %s

                Issues to fix:
                %s

                Missing dimensions:
                %s

                Last judge feedback:
                %s

                Rewrite instructions:
                - Fix the listed issues/missing dimensions.
                - Fix categories first: %s
                - Preserve the required language constraint.
                - Keep the output tightly teacher-ready.
                - Match the teacher task scope exactly; do not omit requested sections or add unrequested content.
                - Output ONLY the final revised content; no JSON, no markdown, no code fences.
                """.formatted(
                safeString(preferredLanguageNormalized),
                safeString(fullUserPrompt),
                safeString(material),
                safeString(taskPrompt),
                safeString(priorCandidate),
                safeString(joinIssues(judgeIssues)),
                safeString(joinIssues(missingDimensions)),
                safeString(lastFeedback),
                safeString(joinIssues(strictV2Enabled ? judgeIssues : List.of()))
        );

        return chatClient
                .prompt()
                .options(options)
                .system(revisionSystem)
                .user(revisionUser)
                .call()
                .content();
    }

    private JudgeResult runJudge(
            String candidate,
            String preferredLanguageNormalized,
            String material,
            String taskPrompt,
            String fullUserPromptContext,
            StudentProfile profile
    ) {
        boolean hasProfile = profile != null;
        String pCond = hasProfile ? safeString(profile.getPrimaryCondition()) : "(not provided)";
        String pProg = hasProfile ? safeString(profile.getProgram()) : "(not provided)";
        String pGrade = hasProfile ? safeString(profile.getGradeYear()) : "(not provided)";
        String pStrengths = hasProfile ? safeString(profile.getStrengths()) : "(not provided)";
        String pInterests = hasProfile ? safeString(profile.getInterests()) : "(not provided)";
        String pStyles = hasProfile ? safeString(profile.getLearningStyles()) : "(not provided)";
        String pAcc = hasProfile ? safeString(profile.getAccommodations()) : "(not provided)";
        String pNotes = hasProfile ? safeString(profile.getNotesForAi()) : "(not provided)";
        String profileGateRule = hasProfile
                ? ""
                : """
                - No student profile was provided: do not fail solely for missing personalized interests or diagnosis-specific tailoring; still require task fidelity, grounding, language, POV, and broadly sound inclusive scaffolding.
                """;

        String judgeSystem = """
                You are an expert verifier for teacher-assistant outputs.
                You will check whether the candidate output fully satisfies the requirements and constraints.
                Be strict: passed=true only if the output follows the teacher task literally (sections, deliverables, scope)
                and is grounded in the provided material where the task depends on that material.
                Return strictly valid JSON only. No markdown or code fences.
                """;

        // Keep the judge strict: it must decide passed=true only if ALL rubric/constraints are met.
        String judgeUser = """
                VerificationMode: CustomPromptHardGate

                OutputLanguageNormalized: %s

                RequiredConstraints:
                - No greetings or sign-offs; no meta commentary (e.g., "as an AI").
                - Output must be teacher-facing content only.
                - Task fidelity: the candidate must implement every explicit requirement in TeacherTaskPrompt (sections, counts, formats).
                  Flag omissions, substitutions, or added content not asked for.
                - Grounding: where the task refers to the material, the candidate must not invent facts, quotes, or requirements absent from TeacherProvidedMaterial unless the task clearly allows generic examples.
                - Narrative point of view: preserve the person/voice used in the TeacherProvidedMaterial (e.g., keep first-person, second-person, or third-person narration as-is; do not change "I..." to "she/he..." or "you...", and do not change "you..." instructions to "the student..." or "I...").
                - Language target: all teacher-facing content must match OutputLanguageNormalized (EN vs KA). Flag unexplained mixing of English and Georgian in the candidate unless the task explicitly requested bilingual output.
                %s
                - It must satisfy the adaptation quality rubric from the original prompt (fit to learner, scaffolding progression,
                  emotional safety, motivation/relevance, cultural/linguistic accessibility, and alignment with learning goals/assessment purpose).
                - Candidate must directly start with the requested teacher-facing content and end immediately after it.

                TeacherProfile (key fields):
                - Condition: %s
                - Program: %s
                - Grade/Year: %s
                - Strengths: %s
                - Interests: %s
                - LearningStyles: %s
                - PreviousAccommodations: %s
                - NotesForAI: %s

                TeacherProvidedMaterial:
                %s

                TeacherTaskPrompt:
                %s

                FullOriginalPromptContext (verbatim context used for generation):
                %s

                CandidateOutputToVerify:
                %s

                Now:
                1) Check adherence/completeness vs the taskPrompt requirements (extract required elements from taskPrompt).
                2) Check grounding: flag content that appears generic or introduces claims not supported by the given material/profile/taskPrompt.
                3) Check for forbidden formatting: code fences, greetings, sign-offs, meta wrappers.
                4) Narrative POV: when the material addresses the same actor (e.g. the student narrator, the reader as "you", or a third-person subject), compare the candidate's person and voice for the same content; if it shifts person (I/we vs you vs he/she/they) without a clear task reason, flag it as a judgeIssue.
                5) Language: verify the candidate matches OutputLanguageNormalized (no unjustified bilingual mixing unless the task asked for it).
                6) Provide missingDimensions (rubric dimensions missing/weak) and judgeIssues (concrete issues).

                Output JSON schema:
                {
                  "passed": boolean,
                  "judgeIssues": string[],
                  "missingDimensions": string[],
                  "lastFeedback": string
                }
                """.formatted(
                safeString(preferredLanguageNormalized),
                profileGateRule,
                pCond,
                pProg,
                pGrade,
                pStrengths,
                pInterests,
                pStyles,
                pAcc,
                pNotes,
                safeString(material),
                safeString(taskPrompt),
                safeString(fullUserPromptContext),
                safeString(candidate)
        );

        String response = chatClient
                .prompt()
                .options(judgeVerificationOptions())
                .system(judgeSystem)
                .user(judgeUser)
                .call()
                .content();

        JudgeResult parsed = parseJudgeJson(response);
        if (parsed != null) {
            return parsed;
        }

        String repairSystem = """
                You are a strict JSON repair utility.
                Return ONLY valid JSON for the requested schema.
                Do not add markdown or code fences.
                """;
        String repairUser = """
                Convert the following model response to valid JSON for this schema:
                {"passed": boolean, "judgeIssues": string[], "missingDimensions": string[], "lastFeedback": string}

                If information is missing, fill safe defaults:
                - passed: false
                - judgeIssues: ["Judge output was not valid JSON"]
                - missingDimensions: []
                - lastFeedback: "JSON repair fallback"

                ResponseToRepair:
                %s
                """.formatted(safeString(response));

        String repaired = chatClient
                .prompt()
                .options(judgeVerificationOptions())
                .system(repairSystem)
                .user(repairUser)
                .call()
                .content();
        parsed = parseJudgeJson(repaired);
        if (parsed != null) {
            return parsed;
        }
        return new JudgeResult(
                false,
                List.of("Judge JSON parse failed after repair attempt"),
                List.of("Judge output was not valid JSON"),
                "JSON parse error",
                List.of(new JudgeIssueDetail(PromptFailureCategory.JSON_PROTOCOL.name(), "Judge output was not valid JSON"))
        );
    }

    private JudgeResult parseJudgeJson(String value) {
        String cleaned = stripCodeFences(value);
        try {
            return objectMapper.readValue(cleaned, JudgeResult.class);
        } catch (JsonProcessingException ex) {
            log.warn("customPrompt.judgeParseFailed error={}", safeString(ex.getMessage()));
            return null;
        }
    }

    private JudgeResult normalizeJudgeResult(JudgeResult raw) {
        if (raw == null) {
            return new JudgeResult(
                    false,
                    List.of("Judge returned empty result"),
                    List.of("Judge output was empty"),
                    "Judge output was empty",
                    List.of(new JudgeIssueDetail(PromptFailureCategory.JSON_PROTOCOL.name(), "Judge output was empty"))
            );
        }
        List<String> normalizedJudgeIssues = raw.judgeIssues() != null ? raw.judgeIssues() : List.of();
        List<String> normalizedMissingDimensions = raw.missingDimensions() != null ? raw.missingDimensions() : List.of();
        String feedback = safeString(raw.lastFeedback());
        boolean containsMissingLanguage = feedback.toLowerCase().matches(".*\\b(missing|not covered|lacking|absent)\\b.*");
        boolean forceFail = !normalizedJudgeIssues.isEmpty()
                || !normalizedMissingDimensions.isEmpty()
                || containsMissingLanguage;
        if (!forceFail) {
            return new JudgeResult(
                    raw.passed(),
                    normalizedJudgeIssues,
                    normalizedMissingDimensions,
                    feedback,
                    raw.categorizedIssues() != null ? raw.categorizedIssues() : List.of()
            );
        }
        return new JudgeResult(
                false,
                normalizedJudgeIssues,
                normalizedMissingDimensions,
                feedback.isBlank() ? "Judge reported unresolved issues." : feedback,
                raw.categorizedIssues() != null ? raw.categorizedIssues() : List.of()
        );
    }

    private String stripCodeFences(String value) {
        String trimmed = safeString(value).trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        String noPrefix = trimmed.replaceFirst("^```(?:json)?\\s*", "");
        return noPrefix.replaceFirst("\\s*```$", "").trim();
    }

    private static String joinIssues(List<String> items) {
        if (items == null || items.isEmpty()) {
            return "-";
        }
        return String.join("; ", items);
    }

    private static List<PromptFailureCategory> uniqueCategories(List<PromptComplianceIssue> issues) {
        if (issues == null || issues.isEmpty()) {
            return List.of();
        }
        return issues.stream().map(PromptComplianceIssue::category).distinct().toList();
    }

    private static void mergeCategoryCounts(Map<PromptFailureCategory, Integer> target, List<PromptComplianceIssue> issues) {
        if (target == null || issues == null || issues.isEmpty()) {
            return;
        }
        for (PromptComplianceIssue issue : issues) {
            target.merge(issue.category(), 1, Integer::sum);
        }
    }

    private static List<PromptFailureCategory> topCategories(Map<PromptFailureCategory, Integer> counts) {
        if (counts == null || counts.isEmpty()) {
            return List.of();
        }
        return counts.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(3)
                .map(Map.Entry::getKey)
                .toList();
    }

    private static List<PromptComplianceIssue> normalizeJudgeIssues(JudgeResult judgeResult) {
        List<PromptComplianceIssue> out = new ArrayList<>();
        if (judgeResult == null) {
            return out;
        }
        if (judgeResult.categorizedIssues() != null && !judgeResult.categorizedIssues().isEmpty()) {
            for (JudgeIssueDetail issue : judgeResult.categorizedIssues()) {
                PromptFailureCategory category = parseCategory(issue.category());
                out.add(PromptComplianceIssue.of(category, safeString(issue.detail())));
            }
            return out;
        }
        if (judgeResult.judgeIssues() != null) {
            out.addAll(judgeResult.judgeIssues().stream().map(PromptComplianceIssue::fromLegacyMessage).toList());
        }
        if (judgeResult.missingDimensions() != null) {
            out.addAll(judgeResult.missingDimensions().stream()
                    .map(s -> PromptComplianceIssue.of(PromptFailureCategory.RUBRIC_GAP, s))
                    .toList());
        }
        return out;
    }

    private static PromptFailureCategory parseCategory(String raw) {
        String value = safeString(raw).toUpperCase(Locale.ROOT);
        for (PromptFailureCategory category : PromptFailureCategory.values()) {
            if (category.name().equals(value)) {
                return category;
            }
        }
        return PromptFailureCategory.TASK_FIDELITY;
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    private static long elapsedMs(Instant start) {
        return Duration.between(start, Instant.now()).toMillis();
    }

    private static VertexAiGeminiChatOptions generationOptionsForMode(String creativityMode) {
        String mode = safeString(creativityMode).toLowerCase(Locale.ROOT);
        if ("creative".equals(mode)) {
            return VertexAiGeminiChatOptions.builder()
                    .temperature(0.6)
                    .topP(0.95)
                    .build();
        }
        if ("balanced".equals(mode)) {
            return VertexAiGeminiChatOptions.builder()
                    .temperature(0.35)
                    .topP(0.9)
                    .build();
        }
        return VertexAiGeminiChatOptions.builder()
                .temperature(0.15)
                .topP(0.8)
                .build();
    }

    /**
     * Deterministic sampling for judge + JSON repair; independent of creativity mode.
     */
    private static VertexAiGeminiChatOptions judgeVerificationOptions() {
        return VertexAiGeminiChatOptions.builder()
                .temperature(0.1)
                .topP(0.85)
                .build();
    }
}

