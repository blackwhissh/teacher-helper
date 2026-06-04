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
    private final String analysisModel;
    private final String translationModel;
    private final String generationFallbackModel;

    public CustomPromptAgentOrchestrator(
            ChatClient.Builder chatClientBuilder,
            ObjectMapper objectMapper,
            @Value("${app.adaptation.custom-prompt.strict-v2-enabled:true}") boolean strictV2Enabled,
            @Value("${app.ai.models.analysis:gemini-3.1-pro-preview}") String analysisModel,
            @Value("${app.ai.models.translation:gemini-2.5-flash}") String translationModel,
            @Value("${teacher-helper.custom-prompt.generation-fallback-model:gemini-2.5-flash}") String generationFallbackModel
    ) {
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.strictV2Enabled = strictV2Enabled;
        this.analysisModel = safeString(analysisModel);
        this.translationModel = safeString(translationModel);
        String fallback = safeString(generationFallbackModel);
        this.generationFallbackModel = fallback.isBlank() ? "gemini-2.5-flash" : fallback;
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
        return generateWithHardGate(
                profile,
                preferredLanguageNormalized,
                creativityMode,
                material,
                taskPrompt,
                userPrompt,
                generationSystemPrompt,
                correlationId,
                maxRetries,
                null
        );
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
            int maxRetries,
            String readyMadePromptId
    ) {
        return generateWithHardGate(
                profile,
                preferredLanguageNormalized,
                creativityMode,
                material,
                taskPrompt,
                userPrompt,
                generationSystemPrompt,
                correlationId,
                maxRetries,
                readyMadePromptId,
                null
        );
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
            int maxRetries,
            String readyMadePromptId,
            String resolvedModelId
    ) {
        return generateWithHardGate(
                profile,
                preferredLanguageNormalized,
                creativityMode,
                material,
                taskPrompt,
                userPrompt,
                generationSystemPrompt,
                correlationId,
                maxRetries,
                readyMadePromptId,
                resolvedModelId,
                null
        );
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
            int maxRetries,
            String readyMadePromptId,
            String resolvedModelId,
            String materialType
    ) {
        String resolvedMaterialType = CustomPromptDeterministicCompliance.normalizeMaterialType(materialType);
        // maxRetries=3 => up to 4 attempts. Attempt 1 is fresh generation; after repeated deterministic
        // failures (same gate, e.g. POV) we switch to rewriteCandidate so the model edits PriorCandidate
        // instead of re-generating from scratch (which often repeats the same mistake).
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
        boolean pendingBoldFormatRetry = false;
        String modelId = resolveModelId(resolvedModelId, preferredLanguageNormalized);
        String activeGenerationModelId = modelId;

        for (int attemptIndex = 0; attemptIndex < maxAttempts; attemptIndex++) {
            int attemptNumber = attemptIndex + 1;
            VertexAiGeminiChatOptions generationOptions = generationOptionsForMode(
                    creativityMode,
                    readyMadePromptId,
                    activeGenerationModelId
            );
            try {
                Instant generationStart = Instant.now();
                // First attempt: always fresh. After one deterministic failure: one more fresh generation
                // with appended constraints. From the second deterministic failure onward: revision pass
                // on the last candidate (surgical fix) instead of discarding and regenerating.
                boolean freshGeneration = attemptIndex == 0
                        || (lastFailureDeterministicOnly && deterministicFailureCount < 2)
                        || pendingBoldFormatRetry;
                if (freshGeneration) {
                    String generationUserPrompt = generationSeed;
                    if (attemptIndex > 0 && (lastFailureDeterministicOnly || pendingBoldFormatRetry)) {
                        StringBuilder fix = new StringBuilder("\n\nFix required before answering:\n");
                        if (!deterministicIssues.isEmpty()) {
                            fix.append("- Previous attempt failed deterministic constraints: ")
                                    .append(joinIssues(deterministicIssues))
                                    .append(".\n");
                        }
                        if (pendingBoldFormatRetry) {
                            fix.append(boldFormattingRetryAppendix(resolvedMaterialType));
                            pendingBoldFormatRetry = false;
                        }
                        fix.append("- Output teacher-facing content only. No greetings, sign-offs, meta commentary, markdown code fences.\n");
                        generationUserPrompt = generationSeed + fix;
                    }
                    candidate = generateCandidate(generationSystemPrompt, generationUserPrompt, generationOptions);
                } else {
                    if (candidate == null || candidate.isBlank()) {
                        candidate = generateCandidate(generationSystemPrompt, generationSeed, generationOptions);
                    } else {
                        log.info(
                                "customPrompt.rewriteCandidate correlationId={} attempt={} afterDeterministicFailures={} deterministicOnlyPrevious={}",
                                safeString(correlationId),
                                attemptNumber,
                                deterministicFailureCount,
                                lastFailureDeterministicOnly
                        );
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
                }
                log.info("customPrompt.phase correlationId={} attempt={} phase={} durationMs={}",
                        safeString(correlationId), attemptNumber, "generateOrRevise", elapsedMs(generationStart));

                String sanitizedCandidate = CustomPromptDeterministicCompliance.sanitizeForGate(candidate, preferredLanguageNormalized);

                deterministicTaggedIssues = CustomPromptDeterministicCompliance.issues(sanitizedCandidate, preferredLanguageNormalized);
                // Narrative POV is only meaningful for narrative/expository prose. Procedural material
                // (lab steps, instructions) is intentionally allowed to use direct "you" address, so
                // skip the POV gate entirely for it to avoid a misfire-driven retry loop.
                if (!"PROCEDURAL".equals(resolvedMaterialType)) {
                    deterministicTaggedIssues.addAll(
                            CustomPromptDeterministicCompliance.pointOfViewIssues(material, sanitizedCandidate, preferredLanguageNormalized)
                    );
                }
                deterministicTaggedIssues.addAll(
                        CustomPromptDeterministicCompliance.chipSpecificIssues(candidate, sanitizedCandidate, readyMadePromptId, resolvedMaterialType)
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
                    judgeIssues = new ArrayList<>(deterministicIssues);
                    missingDimensions = new ArrayList<>(deterministicIssues);
                    boolean povFailure = deterministicTaggedIssues.stream()
                            .anyMatch(i -> i.category() == PromptFailureCategory.POV_MISMATCH);
                    if (povFailure) {
                        lastFeedback = "Deterministic compliance failed. CRITICAL: the output changed narrative person relative to the source. You MUST rewrite in the same grammatical person as the Teacher-provided material (first/second/third person). Do not reframe the passage as a direct address to the reader unless the source already uses 'you'. Specific issues: "
                                + joinIssues(deterministicIssues);
                    } else {
                        lastFeedback = "Deterministic compliance failed; specific issues: " + joinIssues(deterministicIssues);
                    }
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
                        profile,
                        readyMadePromptId,
                        modelId,
                        resolvedMaterialType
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

                if ("dyslexiaAdaptation".equals(safeString(readyMadePromptId).trim()) && judgeIssuesMentionBold(judgeIssues)) {
                    generationSeed = userPrompt + boldFormattingRetryAppendix(resolvedMaterialType);
                    pendingBoldFormatRetry = true;
                    lastFailureDeterministicOnly = true;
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
                log.warn(
                        "Custom prompt hard-gate failed mid-loop correlationId={} attempt={} model={} userPromptChars={}",
                        safeString(correlationId),
                        attemptNumber,
                        activeGenerationModelId,
                        userPrompt.length(),
                        ex
                );
                String issueMessage = ex.getClass().getSimpleName() + ": " + safeString(ex.getMessage());
                List<PromptComplianceIssue> protocolIssue = List.of(PromptComplianceIssue.of(
                        PromptFailureCategory.JSON_PROTOCOL,
                        issueMessage
                ));
                mergeCategoryCounts(categoryCounts, protocolIssue);
                attemptDiagnostics.add(new VerificationAttemptDiagnostic(
                        attemptNumber,
                        "exception",
                        false,
                        uniqueCategories(protocolIssue)
                ));
                judgeIssues = List.of(issueMessage);
                missingDimensions = List.of();
                lastFeedback = issueMessage;
                finalFailureType = VerificationFinalFailureType.UNKNOWN;

                if (isRecoverableGenerationFailure(ex)
                        && canFallbackGenerationModel(activeGenerationModelId)
                        && attemptIndex < maxAttempts - 1) {
                    log.warn(
                            "customPrompt.generationFallback correlationId={} from={} to={} reason={}",
                            safeString(correlationId),
                            activeGenerationModelId,
                            generationFallbackModel,
                            safeString(ex.getMessage())
                    );
                    activeGenerationModelId = generationFallbackModel;
                    candidate = null;
                    sleepBeforeRetry(attemptNumber);
                    continue;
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
                            VerificationFinalFailureType.UNKNOWN,
                            deterministicFailureCount,
                            judgeFailureCount
                    );
                    return new HardGateResult(null, userFacingGenerationError(ex), report);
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
        return callChatContent(systemPrompt, userPrompt, options, "generation");
    }

    private String callChatContent(
            String systemPrompt,
            String userPrompt,
            VertexAiGeminiChatOptions options,
            String phase
    ) {
        try {
            String content = chatClient
                    .prompt()
                    .options(options)
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content();
            if (content == null || content.isBlank()) {
                throw new IllegalStateException(
                        phase + " returned empty content from the model (possible safety block or output token limit)."
                );
            }
            return content;
        } catch (RuntimeException ex) {
            throw new RuntimeException(formatGenerationFailure(ex, phase), ex);
        }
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

        return callChatContent(revisionSystem, revisionUser, options, "revision");
    }

    private JudgeResult runJudge(
            String candidate,
            String preferredLanguageNormalized,
            String material,
            String taskPrompt,
            String fullUserPromptContext,
            StudentProfile profile,
            String readyMadePromptId,
            String modelId,
            String materialType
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
        String resolvedMaterialType = CustomPromptDeterministicCompliance.normalizeMaterialType(materialType);
        String profileGateRule = buildProfileGateRule(hasProfile, readyMadePromptId);
        String chipRubric = chipSpecificRubric(readyMadePromptId, resolvedMaterialType);
        String povConstraint = "PROCEDURAL".equals(resolvedMaterialType)
                ? "- Narrative point of view: NOT enforced for procedural material; instructions may address the student directly with \"you\". Do not flag direct address."
                : "- Narrative point of view: preserve the person/voice used in the TeacherProvidedMaterial (e.g., keep first-person, second-person, or third-person narration as-is; do not change \"I...\" to \"she/he...\" or \"you...\", and do not change \"you...\" instructions to \"the student...\" or \"I...\"). If the source is impersonal/passive, an impersonal adaptation is acceptable.";
        String povStep = "PROCEDURAL".equals(resolvedMaterialType)
                ? "4) Narrative POV: not applicable for procedural material; do not flag direct \"you\" address."
                : "4) Narrative POV: compare person/voice for the adapted passage against the source. If the candidate shifts person (I/we vs you vs he/she/they) relative to the source without a clear task reason, flag it as a judgeIssue.";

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
                %s
                - Language target: all teacher-facing content must match OutputLanguageNormalized (EN vs KA). Flag unexplained mixing of English and Georgian in the candidate unless the task explicitly requested bilingual output.
                %s
                - It must satisfy the adaptation quality rubric from the original prompt (fit to learner, scaffolding progression,
                  emotional safety, motivation/relevance, cultural/linguistic accessibility, and alignment with learning goals/assessment purpose).
                - Candidate must directly start with the requested teacher-facing content and end immediately after it.
                %s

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
                %s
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
                povConstraint,
                profileGateRule,
                safeString(chipRubric),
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
                safeString(candidate),
                povStep
        );

        String response = chatClient
                .prompt()
                .options(judgeVerificationOptions(modelId))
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
                .options(judgeVerificationOptions(modelId))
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

    private VertexAiGeminiChatOptions generationOptionsForMode(
            String creativityMode,
            String readyMadePromptId,
            String modelId
    ) {
        String mode = safeString(creativityMode).toLowerCase(Locale.ROOT);
        double temperature;
        double topP;
        if ("creative".equals(mode)) {
            temperature = 0.6;
            topP = 0.95;
        } else if ("balanced".equals(mode)) {
            temperature = 0.35;
            topP = 0.9;
        } else {
            temperature = 0.15;
            topP = 0.8;
        }
        // Format-sensitive chips clamp harder: we want consistent structure, not creative variation.
        if (isStructureSensitiveChip(readyMadePromptId)) {
            // Absolute override — lower than even "strict" mode's 0.15 baseline.
            // This makes the model converge on a single structural approach across runs.
            temperature = 0.08;
            topP = 0.70;
        } else if (isFormatHeavyChip(readyMadePromptId)) {
            temperature = Math.min(temperature, 0.20);
            topP = Math.min(topP, 0.82);
        }
        int maxOutputTokens = isStructureSensitiveChip(readyMadePromptId) ? 8192 : 4096;
        return VertexAiGeminiChatOptions.builder()
                .model(modelId)
                .temperature(temperature)
                .topP(topP)
                .maxOutputTokens(maxOutputTokens)
                .build();
    }

    /**
     * Chips whose output format must be highly consistent across runs regardless of creativity mode.
     * Temperature is clamped to an absolute low value (lower than "strict" mode baseline).
     */
    private static boolean isStructureSensitiveChip(String readyMadePromptId) {
        if (readyMadePromptId == null) {
            return false;
        }
        String id = readyMadePromptId.trim();
        // dyslexiaAdaptation: must always produce prose paragraphs, never lists; two runs must look similar.
        // vocabularyGlossary: must always produce a consistent table/row format.
        // stepByStep: numbered steps + check markers must appear consistently.
        return "dyslexiaAdaptation".equals(id)
                || "vocabularyGlossary".equals(id)
                || "stepByStep".equals(id);
    }

    private static boolean isFormatHeavyChip(String readyMadePromptId) {
        if (readyMadePromptId == null) {
            return false;
        }
        String id = readyMadePromptId.trim();
        return "guidedQuestions".equals(id)
                || "alternativeAssessment".equals(id);
    }

    private static String buildProfileGateRule(boolean hasProfile, String readyMadePromptId) {
        if (!hasProfile) {
            return """
                    - No student profile was provided: do not fail solely for missing personalized interests or diagnosis-specific tailoring; still require task fidelity, grounding, language, POV, and broadly sound inclusive scaffolding.
                    """;
        }
        if ("dyslexiaAdaptation".equals(safeString(readyMadePromptId).trim())) {
            return """
                    - Student profile is present: the adapted MAIN TEXT must reflect the learner in ways that affect READING LOAD — vocabulary level, sentence length, chunking, pacing, and emphasis (e.g. bolding) aligned to condition, strengths, and learning styles where the teacher task allows.
                    - Do NOT fail solely because the output does not add unrelated lesson elements (e.g. game metaphors, coding/UI analogies, interactive choice menus, explicit praise lines, or multisensory activities) unless TeacherTaskPrompt explicitly requires them. NotesForAI suggestions are optional enrichments for this chip, not hard requirements.
                    """;
        }
        return """
                - HIGHEST PRIORITY: because a student profile is provided, the candidate MUST visibly tailor vocabulary, examples, scaffolding, and format to that profile (condition, strengths, interests, learning styles). If the output reads as generic advice that ignores the profile, fail with a judgeIssue referencing the specific profile field that was ignored.
                """;
    }

    private static String chipSpecificRubric(String readyMadePromptId) {
        return chipSpecificRubric(readyMadePromptId, "NARRATIVE");
    }

    private static String chipSpecificRubric(String readyMadePromptId, String materialType) {
        if (readyMadePromptId == null || readyMadePromptId.isBlank()) {
            return "";
        }
        String type = CustomPromptDeterministicCompliance.normalizeMaterialType(materialType);
        switch (readyMadePromptId.trim()) {
            case "dyslexiaAdaptation":
                return switch (type) {
                    case "EXPOSITORY" -> """
                            Chip-specific rubric (dyslexiaAdaptation — EXPOSITORY material: articles, textbook sections, definitions):
                            - Expected shape: short, scannable paragraphs under short TOPIC mini-headings. The source's own headings and short lists/tables MAY be kept; do NOT fail for retaining a heading or a short list that exists in the source.
                            - Each topic mini-heading MUST be a bold-only line using markdown (e.g. **Main causes**), not an unformatted plain-text title on its own line.
                            - Do NOT enforce narrative person: expository text is often impersonal/passive, and an impersonal adaptation is correct.
                            - Flag if sentences are long and complex instead of short and scannable, or if paragraphs are dense blocks instead of chunked passages.
                            - Flag if **bold** is not used on important terms, names, and central ideas drawn from the source (not just one or two bold words in a long passage).
                            - Flag if the candidate produces a vocabulary glossary or word-definitions list; that belongs to a separate chip.
                            """;
                    case "PROCEDURAL" -> """
                            Chip-specific rubric (dyslexiaAdaptation — PROCEDURAL material: lab steps, instructions, recipes, worksheets):
                            - Expected shape: a numbered or bulleted list with ONE short action per item; keep the source's step order. Do NOT fail for using a list — a list is REQUIRED here.
                            - Flag if the candidate flattens the steps into flowing prose paragraphs.
                            - Direct "you" address is acceptable and expected; do NOT flag it.
                            - Flag if a single step bundles several actions, or if a prerequisite step from the source was dropped.
                            - Flag if **bold** is not used on the action verb / key object of steps.
                            """;
                    default -> """
                            Chip-specific rubric (dyslexiaAdaptation — NARRATIVE material: stories, memoir, fiction):
                            - Expected shape: ONLY the adapted passage as continuous short paragraphs. Do NOT fail for missing a preamble, title, introduction, or section/chapter headings. Conversely, flag as task drift if the candidate adds a separate introduction about the author/genre, markdown headings (# / ## / ###), or invented chapter labels (e.g. "თავი 1", "Chapter 1") when TeacherTaskPrompt requires plain adapted prose only.
                            - Flag if the candidate still produces a vocabulary glossary or word-definitions list; that belongs to a separate chip.
                            - Flag if sentences are long and complex instead of short and scannable, or if paragraphs are dense blocks instead of chunked passages.
                            - Flag if content is narrowly framed for dyslexia only (the audience must also cover ADHD, working-memory, processing-speed, and general reading-support profiles, personalized to this student's profile if provided).
                            """;
                };
            case "vocabularyGlossary":
                return """
                        Chip-specific rubric (vocabularyGlossary):
                        - Flag if tier 2 academic/high-utility words are not prioritized over tier 1 basic words; glossary must focus on the words that actually block comprehension.
                        - Flag if any entry is missing a student-friendly definition or a concrete example sentence grounded in the provided material or the student's interests.
                        - Flag if the glossary is not rendered as a clean, consistent list/table format.
                        """;
            case "guidedQuestions":
                return """
                        Chip-specific rubric (guidedQuestions):
                        - Flag if the questions do not layer across Bloom's taxonomy (remember/understand -> apply/analyze -> evaluate/create); a flat, single-level set must fail.
                        - Flag if the questions do not connect to the provided material or drift into generic prompts.
                        - Flag if wording is not adjusted to the student's reading level when a profile is provided.
                        """;
            case "alternativeAssessment":
                return """
                        Chip-specific rubric (alternativeAssessment):
                        - Flag if the assessment does not clearly measure the same learning goal as the original material/task.
                        - Flag if no alternative modality is offered (e.g., oral, visual, performance, portfolio) suited to the student's profile.
                        - Flag if success criteria / a simple rubric are missing.
                        """;
            case "stepByStep":
                return """
                        Chip-specific rubric (stepByStep):
                        - Flag if steps are not short, numbered, and single-action; compound steps must fail.
                        - Flag if checkpoints / "check your understanding" prompts are missing between clusters of steps.
                        - Flag if the sequence skips a prerequisite action a struggling learner would need.
                        """;
            case "graphicOrganizers":
                return """
                        Chip-specific rubric (graphicOrganizers):
                        - Flag if only prose is returned; the output must describe a concrete organizer layout (table, T-chart, concept map, timeline, etc.) the teacher can reproduce.
                        - Flag if the organizer's structure is not matched to the cognitive task in the material (cause/effect, sequence, compare/contrast, main idea+details, etc.).
                        - Flag if fields/cells are not labeled clearly for student use.
                        """;
            case "readingGuide":
                return """
                        Chip-specific rubric (readingGuide):
                        - Flag if the guide does not include pre-reading, during-reading, and post-reading supports.
                        - Flag if it does not direct attention to specific passages, headings, or sections of the provided material.
                        - Flag if it does not include at least one comprehension check or think-aloud cue.
                        """;
            case "multisensoryActivities":
                return """
                        Chip-specific rubric (multisensoryActivities):
                        - Flag if fewer than two distinct sensory channels (visual, auditory, kinesthetic/tactile) are engaged.
                        - Flag if activities are not tied to the learning goal implied by the material.
                        - Flag if activities ignore the student's learning styles/interests when a profile is provided.
                        """;
            case "parentNote":
                return """
                        Chip-specific rubric (parentNote):
                        - Flag if the note does not lead with the student's strengths or progress before discussing challenges.
                        - Flag if the tone is not warm, respectful, and parent-facing (no teacher jargon, no deficit-first framing).
                        - Flag if it does not include a concrete, doable home-support suggestion.
                        """;
            default:
                return "";
        }
    }

    /**
     * Deterministic sampling for judge + JSON repair; independent of creativity mode.
     */
    private VertexAiGeminiChatOptions judgeVerificationOptions(String modelId) {
        return VertexAiGeminiChatOptions.builder()
                .model(modelId)
                .temperature(0.1)
                .topP(0.85)
                .build();
    }

    private String resolveModelId(String resolvedModelId, String preferredLanguageNormalized) {
        String explicit = safeString(resolvedModelId);
        if (!explicit.isBlank()) {
            return explicit;
        }
        return analysisModel.isBlank() ? "gemini-3.1-pro-preview" : analysisModel;
    }

    private static boolean judgeIssuesMentionBold(List<String> issues) {
        if (issues == null || issues.isEmpty()) {
            return false;
        }
        for (String issue : issues) {
            String lower = safeString(issue).toLowerCase(Locale.ROOT);
            if (lower.contains("bold") || lower.contains("mini-heading")) {
                return true;
            }
        }
        return false;
    }

    private boolean canFallbackGenerationModel(String activeModelId) {
        String active = safeString(activeModelId);
        String fallback = generationFallbackModel;
        return !active.isBlank() && !active.equalsIgnoreCase(fallback);
    }

    private static boolean isRecoverableGenerationFailure(Throwable ex) {
        if (ex == null) {
            return false;
        }
        String message = safeString(ex.getMessage()).toLowerCase(Locale.ROOT);
        if (message.contains("failed to generate content")
                || message.contains("resource_exhausted")
                || message.contains("resource exhausted")
                || message.contains("429")
                || message.contains("empty content")
                || message.contains("output token")
                || message.contains("timed out")
                || message.contains("timeout")
                || message.contains("unavailable")) {
            return true;
        }
        Throwable cause = ex.getCause();
        if (cause != null && cause != ex) {
            return isRecoverableGenerationFailure(cause);
        }
        return false;
    }

    private static String formatGenerationFailure(RuntimeException ex, String phase) {
        String root = safeString(ex.getMessage());
        if (root.contains("Failed to generate content")) {
            return "Failed to generate content during " + phase
                    + " (Vertex/Gemini returned no text—often quota, capacity, or input/output size). Root: " + root;
        }
        return root.isBlank() ? "Generation failed during " + phase : root;
    }

    private static String userFacingGenerationError(Exception ex) {
        if (isRecoverableGenerationFailure(ex)) {
            return "Gemini could not generate text after several attempts (quota, capacity, or the paste may be too long). "
                    + "Try a shorter excerpt, select gemini-2.5-flash as the analysis model, or wait a minute and retry.";
        }
        return "Agent hard-gate encountered an error: " + safeString(ex.getMessage());
    }

    private static void sleepBeforeRetry(int attemptNumber) {
        try {
            Thread.sleep(Math.min(8_000L, 1_500L * attemptNumber));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private static String boldFormattingRetryAppendix(String materialType) {
        String type = CustomPromptDeterministicCompliance.normalizeMaterialType(materialType);
        return switch (type) {
            case "EXPOSITORY" -> """
                    - CRITICAL FORMAT: Every section label must be its own line as markdown bold only (e.g. **Main idea**), never a plain-text title without ** markers.
                    - Bold each important term, name, date, and central idea from the source at first mention in your wording.
                    - Do not use # markdown headings; use **topic** lines only.
                    """;
            case "PROCEDURAL" -> """
                    - CRITICAL FORMAT: Bold the action verb and key object in each step (e.g. **Measure** 50 ml of **water**).
                    - Phase labels must be bold-only lines (e.g. **Before you start**).
                    """;
            default -> """
                    - CRITICAL FORMAT: Section mini-headings must be bold-only lines (e.g. **The Inspection**). Bold names and key terms (**Akaki**, **home**).
                    - Preserve narrative person from the source.
                    """;
        };
    }
}

