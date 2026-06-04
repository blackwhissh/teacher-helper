package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedUnitPlanResponse;
import com.newton.teacher_helper.adaptation.customprompt.CustomPromptAgentOrchestrator;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptVerificationReport;
import com.newton.teacher_helper.ai.AiModelDtos.ResolvedModel;
import com.newton.teacher_helper.ai.AiModelService;
import com.newton.teacher_helper.student.StudentProfile;
import com.newton.teacher_helper.student.StudentProfileRepository;
import com.newton.teacher_helper.unit.UnitPlan;
import com.newton.teacher_helper.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vertexai.gemini.VertexAiGeminiChatOptions;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class AdaptationService {

    private static final Logger log = LoggerFactory.getLogger(AdaptationService.class);

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final AdaptedUnitPlanRepository adaptedUnitPlanRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final CustomPromptAgentOrchestrator customPromptAgentOrchestrator;
    private final AiModelService aiModelService;
    private final int customPromptMaxRetries;
    private final long customPromptCacheTtlMs;
    private final int customPromptMaterialMaxChars;
    private final int customPromptGenerationMaterialMaxChars;
    private final Map<String, CachedCustomPromptResult> customPromptCache = new ConcurrentHashMap<>();

    public AdaptationService(ChatClient.Builder chatClientBuilder,
                             ObjectMapper objectMapper,
                             AdaptedUnitPlanRepository adaptedUnitPlanRepository,
                             StudentProfileRepository studentProfileRepository,
                             CustomPromptAgentOrchestrator customPromptAgentOrchestrator,
                             AiModelService aiModelService,
                             @Value("${teacher-helper.custom-prompt.max-retries:3}") int customPromptMaxRetries,
                             @Value("${teacher-helper.custom-prompt.cache-ttl-ms:0}") long customPromptCacheTtlMs,
                             @Value("${teacher-helper.custom-prompt.material-max-chars:16000}") int customPromptMaterialMaxChars,
                             @Value("${teacher-helper.custom-prompt.generation-material-max-chars:14000}") int customPromptGenerationMaterialMaxChars) {
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.adaptedUnitPlanRepository = adaptedUnitPlanRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.customPromptAgentOrchestrator = customPromptAgentOrchestrator;
        this.aiModelService = aiModelService;
        this.customPromptMaxRetries = Math.max(0, customPromptMaxRetries);
        this.customPromptCacheTtlMs = Math.max(0L, customPromptCacheTtlMs);
        this.customPromptMaterialMaxChars = Math.max(1024, customPromptMaterialMaxChars);
        this.customPromptGenerationMaterialMaxChars = Math.max(1024, customPromptGenerationMaterialMaxChars);
    }

    public AdaptedUnitPlanResponse adaptForStudent(User user, UnitPlan unit, StudentProfile profile, String preferredLanguage) {
        return adaptForStudent(user, unit, profile, preferredLanguage, null, null);
    }

    public AdaptedUnitPlanResponse adaptForStudent(User user,
                                                   UnitPlan unit,
                                                   StudentProfile profile,
                                                   String preferredLanguage,
                                                   String analysisModel,
                                                   String translationModel) {
        String normalizedLanguage = normalizeLanguage(preferredLanguage, profile.getPreferredLanguage());
        ResolvedModel resolvedModel = aiModelService.resolveModel(false, analysisModel, translationModel);
        String prompt = buildPrompt(unit, profile, normalizedLanguage);

        try {
            String response = chatClient.prompt()
                    .options(VertexAiGeminiChatOptions.builder()
                            .model(resolvedModel.modelId())
                            .build())
                    .system("""
                            You are an expert in inclusive education and IB curriculum design.
                            Return strictly valid JSON only.
                            Do not include markdown, code fences, or extra commentary.

                            QUALITY RULES (CRITICAL):
                            - All adaptations must be concrete, detailed, and directly implementable by a classroom teacher.
                            - Preserve learning goals but change scaffolds, supports, and access to assessment.
                            - Show clear differentiation and scaffolding (from easier / more supported to more complex / independent).
                            - Explicitly weave in the student’s strengths, interests, and preferred learning styles.
                            - Include realistic accommodations for instruction AND assessment (not only one of them).
                            - Do not include greetings, sign-offs, disclaimers, or conversational wrappers.
                            - Start directly with the requested JSON content and end immediately after it.
                            
                            QUALITY RUBRIC - PSYCHOLOGICAL AND PEDAGOGICAL (CRITICAL):
                            - Fit to learner profile: match age/grade/skill level and needs; avoid unrealistic assumptions.
                            - Cognitive load and clarity: short, numbered, unambiguous steps; avoid dense instruction blocks.
                            - Scaffolding and support: prior-knowledge activation, guided practice, then independent practice.
                            - Emotional safety and self-efficacy: include early achievable wins and low-stakes correction opportunities.
                            - Motivation and relevance: connect tasks to stated interests and meaningful contexts where possible.
                            - Cultural and linguistic accessibility: use accessible language and culturally inclusive examples.
                            - Goal alignment: preserve intended learning goals and keep assessments aligned to target skills.
                            
                            Before returning JSON, silently self-check against the rubric.
                            If any dimension is weak, revise until the response is teacher-ready.
                            """)
                    .user(prompt)
                    .call()
                    .content();

            ParsedAdaptation parsed = parseModelResponse(response);
            AdaptedUnitPlan saved = saveAdaptation(user.getId(), unit.getId(), profile.getId(), normalizedLanguage, parsed);
            return mapEntityToResponse(saved, profile.getStudentName(), null, resolvedModel);
        } catch (Exception ex) {
            log.error(
                    "Gemini adaptForStudent failed. unitId={}, profileId={}, teacherId={}, language={}, promptLength={}",
                    unit.getId(),
                    profile.getId(),
                    user.getId(),
                    normalizedLanguage,
                    prompt != null ? prompt.length() : 0,
                    ex
            );
            return new AdaptedUnitPlanResponse(
                    null,
                    unit.getId(),
                    profile.getId(),
                    profile.getStudentName(),
                    normalizedLanguage,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    "Gemini generation failed: " + safeErrorMessage(ex),
                    null,
                    resolvedModel.modelId(),
                    resolvedModel.role()
            );
        }
    }

    public CustomPromptResponse runCustomPrompt(StudentProfile profile,
                                                String preferredLanguage,
                                                String creativityMode,
                                                String material,
                                                String taskPrompt) {
        return runCustomPrompt(profile, preferredLanguage, creativityMode, material, taskPrompt, null);
    }

    public CustomPromptResponse runCustomPrompt(StudentProfile profile,
                                                String preferredLanguage,
                                                String creativityMode,
                                                String material,
                                                String taskPrompt,
                                                String readyMadePromptId) {
        return runCustomPrompt(
                profile,
                preferredLanguage,
                creativityMode,
                material,
                taskPrompt,
                readyMadePromptId,
                null,
                null
        );
    }

    public CustomPromptResponse runCustomPrompt(StudentProfile profile,
                                                String preferredLanguage,
                                                String creativityMode,
                                                String material,
                                                String taskPrompt,
                                                String readyMadePromptId,
                                                String analysisModel,
                                                String translationModel) {
        return runCustomPrompt(
                profile,
                preferredLanguage,
                creativityMode,
                material,
                taskPrompt,
                readyMadePromptId,
                analysisModel,
                translationModel,
                null
        );
    }

    public CustomPromptResponse runCustomPrompt(StudentProfile profile,
                                                String preferredLanguage,
                                                String creativityMode,
                                                String material,
                                                String taskPrompt,
                                                String readyMadePromptId,
                                                String analysisModel,
                                                String translationModel,
                                                String materialType) {
        Instant start = Instant.now();
        String correlationId = UUID.randomUUID().toString();
        boolean hasProfile = profile != null;
        Long responseProfileId = hasProfile ? profile.getId() : null;
        String responseStudentName = hasProfile ? profile.getStudentName() : null;
        String normalizedLanguage = normalizeLanguage(
                preferredLanguage,
                hasProfile ? profile.getPreferredLanguage() : null
        );
        boolean outputGeorgian = "KA".equals(normalizedLanguage);
        String languageRule = outputGeorgian
                ? """
                LANGUAGE (read carefully):
                - All instructions, requirements, and rubric in this message are written in English for precision and consistency.
                - Your final teacher-facing OUTPUT must be written entirely in Georgian (ქართული) only.
                - Do not include English sentences, headings, or bilingual explanations in the output unless the teacher explicitly asked for them.
                - Think through requirements in English if helpful, then write only the Georgian teacher-ready material.
                """
                : """
                LANGUAGE:
                - All instructions in this message are in English.
                - Your final teacher-facing OUTPUT must be entirely in English.
                """;
        String normalizedCreativityMode = normalizeCreativityMode(creativityMode);
        boolean requiresTranslation = aiModelService.taskRequiresTranslation(taskPrompt);
        ResolvedModel resolvedModel = aiModelService.resolveModel(requiresTranslation, analysisModel, translationModel);
        String rawMaterial = safeString(material);
        int materialCap = Math.min(customPromptMaterialMaxChars, customPromptGenerationMaterialMaxChars);
        String materialForOrchestrator;
        if (rawMaterial.length() > materialCap) {
            log.warn("customPrompt.materialTruncated correlationId={} originalLength={} maxChars={}",
                    correlationId, rawMaterial.length(), materialCap);
            materialForOrchestrator = "NOTE: Only the first "
                    + materialCap
                    + " characters of the teacher-provided material appear below (model limit). "
                    + "If the task refers to content you cannot see, follow only the visible text; do not invent facts from later pages or sections.\n\n"
                    + rawMaterial.substring(0, materialCap);
        } else {
            materialForOrchestrator = rawMaterial;
        }
        String longSourceCondenseRule = rawMaterial.length() > 10_000
                ? """
                
                LONG SOURCE (CRITICAL): The pasted material is long. Produce a condensed accessible version (roughly half the length of a full rewrite) that still covers every major section/topic in the same order. Use short paragraphs and **bold** topic lines. Do not try to mirror every sentence of the source.
                """
                : "";
        String cacheKey = buildCustomPromptCacheKey(
                responseProfileId,
                normalizedLanguage,
                normalizedCreativityMode,
                resolvedModel.modelId(),
                materialForOrchestrator,
                taskPrompt
        );
        CustomPromptResponse cached = readCachedCustomPrompt(cacheKey);
        if (cached != null) {
            log.info("customPrompt.cache correlationId={} hit=true durationMs={}",
                    correlationId, Duration.between(start, Instant.now()).toMillis());
            return cached;
        }

        String roleAndScope = hasProfile
                ? """
                You will generate adapted materials for ONE specific special-needs student.

                ALWAYS treat the student profile as primary. Do not give generic advice.
                """
                : """
                No student profile was selected. Do not invent a named learner, student name, or specific diagnosis.

                Produce teacher-ready materials from the material and task using sound inclusive-education practices.
                Keep accommodations and examples general enough for any teacher to apply when relevant; do not claim to know an individual learner.
                """;
        String tailoringRule = hasProfile
                ? "- Everything must be tailored to this specific learner and their needs."
                : "- Without a named learner, keep differentiation general and clearly optional for the teacher to target as needed.";
        String rubricFit = hasProfile
                ? "- Fit to this learner profile (age, grade, current skills, diagnosis, strengths)."
                : "- Fit to inclusive classroom practice (no invented personal traits or interests).";
        String rubricMotivation = hasProfile
                ? "- Motivation and relevance through the learner's interests and authentic contexts."
                : "- Motivation and relevance through accessible, culturally inclusive contexts (no invented personal interests).";
        String rubricLinguistic = hasProfile
                ? "- Cultural and linguistic accessibility for this student's language profile."
                : "- Cultural and linguistic accessibility appropriate to the task and material.";

        String prompt = """
                %s

                You are an expert in inclusive education and IB curriculum design.
                %s

                Student Profile (sanitized):
                - Condition: %s
                - Program: %s
                - Grade/Year: %s
                - Strengths: %s
                - Interests: %s
                - Learning Styles: %s
                - Previous Accommodations: %s
                - Notes for AI: %s

                Condition-specific guidance:
                %s

                Teacher-provided material (may be homework, unit text, book excerpt, etc.):
                %s

                Teacher request to the AI:
                %s

                CRITICAL QUALITY RULES:
                - HIGHEST PRIORITY: When a student profile is present, every section, sentence, example, and format choice must be tailored to that specific learner. Treat the student profile as a hard constraint, not a suggestion.
                - Follow the Teacher request to the AI exactly in scope: include every requested section, format, bullet count, and constraint.
                - Ground the adaptation in the Teacher-provided material. Do not invent facts, page numbers, quotes, or curriculum details not present in the material unless the task explicitly asks for generic examples.
                - If the task and material conflict, treat the material as the source of truth and only add clearly-labelled assumptions when unavoidable.
                - Preserve the narrative point of view used in the Teacher-provided material (for example, keep first-person, second-person, or third-person voice as-is; do not rewrite "I..." text as "she/he..." or "you...", and do not rewrite "you..." instructions as "the student..." or "I...").
                - Language target: follow the LANGUAGE section above for all teacher-facing content; do not mix English and Georgian in the same output unless the teacher explicitly asked for bilingual text.
                - All suggestions must be realistically implementable in a classroom.
                %s
                - Show clear scaffolding and differentiation (easier → more complex).
                - Make instructions concrete, step-by-step, and teacher-ready.
                - Explicitly build in supports, accommodations, and access to assessment.
                - Avoid meta-commentary about being an AI; write directly to the teacher.
                - Do not write greetings, intros, outros, or "let me know" endings.
                - Start directly with the requested content and end right after the last useful line.
                
                ADAPTATION QUALITY RUBRIC (APPLY TO ALL OUTPUT):
                %s
                - Manageable cognitive load and clear, short, numbered instruction steps.
                - Scaffolding sequence (prior knowledge → guided practice → independent practice).
                - Emotional safety (early wins, supportive wording, low-stakes retries).
                %s
                %s
                - Alignment with target learning goals and assessment purpose.
                
                Silently revise your response until it satisfies all rubric dimensions.
                %s
                """.formatted(
                languageRule,
                roleAndScope,
                hasProfile ? safeString(profile.getPrimaryCondition()) : "(not provided)",
                hasProfile ? safeString(profile.getProgram()) : "(not provided)",
                hasProfile ? safeString(profile.getGradeYear()) : "(not provided)",
                hasProfile ? safeString(profile.getStrengths()) : "(not provided)",
                hasProfile ? safeString(profile.getInterests()) : "(not provided)",
                hasProfile ? safeString(profile.getLearningStyles()) : "(not provided)",
                hasProfile ? safeString(profile.getAccommodations()) : "(not provided)",
                hasProfile ? safeString(profile.getNotesForAi()) : "(not provided)",
                conditionSpecificGuidelines(hasProfile ? profile.getPrimaryCondition() : null),
                materialForOrchestrator,
                safeString(taskPrompt),
                tailoringRule,
                rubricFit,
                rubricMotivation,
                rubricLinguistic,
                longSourceCondenseRule
        );

        String generationSystemPrompt = """
                You are an expert in inclusive education and IB curriculum design.
                Instructions you receive are in English for precision; if the user prompt requires Georgian output, write only Georgian teacher-facing text.
                Follow the teacher's task literally: same sections, deliverables, and scope—no omissions, no unrequested extras.
                Ground content in the provided material when the task depends on it; do not fabricate specifics.
                Focus on practical, student-centred adaptations.
                NARRATIVE VOICE: When the task is to adapt or rewrite an existing text, preserve the grammatical person of the SOURCE. If the source is first-person (Georgian "მე" / first-person verbs), the adapted text must stay first-person; do NOT switch the narrative to second-person ("you"/"შენ") or to external third-person about the narrator unless the source does. Output only the adapted passage: no preamble, no separate introduction, no markdown headings (#), and no invented chapter/section titles unless the teacher task explicitly requires them.
                Do not include greetings, sign-offs, disclaimers, or chatty wrappers.
                Start immediately with the requested teacher-facing content.
                End immediately after the requested content.
                """;

        try {
            CustomPromptAgentOrchestrator.HardGateResult gateResult = customPromptAgentOrchestrator.generateWithHardGate(
                    profile,
                    normalizedLanguage,
                    normalizedCreativityMode,
                    materialForOrchestrator,
                    taskPrompt,
                    prompt,
                    generationSystemPrompt,
                    correlationId,
                    customPromptMaxRetries,
                    readyMadePromptId,
                    resolvedModel.modelId(),
                    materialType
            );

            if (gateResult.verificationReport().passed()) {
                CustomPromptVerificationReport verificationReport = verificationReportWithModel(
                        gateResult.verificationReport(),
                        resolvedModel
                );
                CustomPromptResponse response = new CustomPromptResponse(
                        responseProfileId,
                        responseStudentName,
                        normalizedLanguage,
                        safeString(taskPrompt),
                        safeString(gateResult.generatedContent()),
                        null,
                        verificationReport,
                        correlationId,
                        "strict-v2",
                        resolvedModel.modelId(),
                        resolvedModel.role()
                );
                writeCachedCustomPrompt(cacheKey, response);
                log.info("customPrompt.completed correlationId={} passed=true attempts={} durationMs={}",
                        correlationId,
                        gateResult.verificationReport() != null ? gateResult.verificationReport().attempts() : 0,
                        Duration.between(start, Instant.now()).toMillis());
                return response;
            }

            log.info("customPrompt.completed correlationId={} passed=false attempts={} durationMs={}",
                    correlationId,
                    gateResult.verificationReport() != null ? gateResult.verificationReport().attempts() : 0,
                    Duration.between(start, Instant.now()).toMillis());
            return new CustomPromptResponse(
                    responseProfileId,
                    responseStudentName,
                    normalizedLanguage,
                    safeString(taskPrompt),
                    null,
                    gateResult.errorMessage(),
                    verificationReportWithModel(gateResult.verificationReport(), resolvedModel),
                    correlationId,
                    "strict-v2",
                    resolvedModel.modelId(),
                    resolvedModel.role()
            );
        } catch (Exception ex) {
            log.error(
                    "Gemini runCustomPrompt failed. profileId={}, language={}, materialLength={}, taskPromptLength={}",
                    responseProfileId,
                    normalizedLanguage,
                    material != null ? material.length() : 0,
                    taskPrompt != null ? taskPrompt.length() : 0,
                    ex
            );
            log.info("customPrompt.completed correlationId={} passed=false durationMs={}",
                    correlationId, Duration.between(start, Instant.now()).toMillis());
            return new CustomPromptResponse(
                    responseProfileId,
                    responseStudentName,
                    normalizedLanguage,
                    safeString(taskPrompt),
                    null,
                    "Gemini generation failed: " + safeErrorMessage(ex),
                    null,
                    correlationId,
                    "strict-v2",
                    resolvedModel.modelId(),
                    resolvedModel.role()
            );
        }
    }

    private static String stripPoliteWrappers(String value, String language) {
        String text = safeString(value);
        if (text.isBlank()) {
            return text;
        }
        String result = text;

        // Handle common Georgian intros/outros that the model sometimes adds.
        if ("KA".equalsIgnoreCase(safeString(language))) {
            String[] intros = {
                    "გთხოვთ გაითვალისწინოთ, რომ პასუხები მოცემულია ქართულ ენაზე.",
                    "გამარჯობა! მოხარული ვარ, რომ დაგეხმარებით",
                    "გამარჯობა! მოხარული ვარ, რომ დაგეხმარებით ამ კონკრეტული მოსწავლისთვის მასალების ადაპტირებაში."
            };
            for (String intro : intros) {
                result = result.replace(intro, "");
            }

            String[] outros = {
                    "ვიმედოვნებ, ეს დავალებები და რჩევები დაგეხმარებათ! თუ რაიმე სხვა კითხვა გაქვთ, მომწერეთ!",
                    "ვიმედოვნებ, ეს დავალებები და რჩევები დაგეხმარებათ! თუ რაიმე სხვა კითხვა გაქვთ, მოგწერეთ!"
            };
            for (String outro : outros) {
                result = result.replace(outro, "");
            }
        }

        // Remove common line-level greetings/outros in both English and Georgian.
        result = result.replaceAll("(?im)^\\s*(hello|hi|dear teacher|greetings)[^\\n]*\\n?", "");
        result = result.replaceAll("(?im)^\\s*(გამარჯობა|მოგესალმებით)[^\\n]*\\n?", "");
        result = result.replaceAll("(?im)\\n?\\s*(i hope this helps[^\\n]*|let me know if you need anything else[^\\n]*|if you have any questions[^\\n]*)\\s*$", "");
        result = result.replaceAll("(?im)\\n?\\s*(ვიმედოვნებ[^\\n]*|თუ რაიმე სხვა კითხვა გაქვთ[^\\n]*)\\s*$", "");

        return result.trim();
    }

    private static String stripAsterisks(String value) {
        String text = safeString(value);
        if (text.isBlank()) {
            return text;
        }
        return text.replace("*", "");
    }

    public List<AdaptedUnitPlanResponse> getAdaptationsForUnit(User user, Long unitPlanId) {
        List<AdaptedUnitPlan> adaptations = adaptedUnitPlanRepository.findByUnitPlanIdAndTeacherId(unitPlanId, user.getId());
        Map<Long, String> studentNamesById = studentProfileRepository.findByTeacherId(user.getId()).stream()
                .collect(Collectors.toMap(StudentProfile::getId, StudentProfile::getStudentName));
        return adaptations.stream()
                .map(adaptation -> mapEntityToResponse(
                        adaptation,
                        studentNamesById.get(adaptation.getStudentProfileId()),
                        null,
                        null
                ))
                .toList();
    }

    public Optional<AdaptedUnitPlanResponse> getAdaptation(User user, Long adaptationId) {
        return adaptedUnitPlanRepository.findById(adaptationId)
                .filter(adaptation -> adaptation.getTeacherId().equals(user.getId()))
                .map(adaptation -> {
                    String studentName = studentProfileRepository.findById(adaptation.getStudentProfileId())
                            .filter(p -> p.getTeacherId().equals(user.getId()))
                            .map(StudentProfile::getStudentName)
                            .orElse(null);
                    return mapEntityToResponse(adaptation, studentName, null, null);
                });
    }

    public boolean deleteAdaptation(User user, Long adaptationId) {
        Optional<AdaptedUnitPlan> existing = adaptedUnitPlanRepository.findById(adaptationId)
                .filter(adaptation -> adaptation.getTeacherId().equals(user.getId()));
        if (existing.isEmpty()) {
            return false;
        }
        adaptedUnitPlanRepository.delete(existing.get());
        return true;
    }

    private AdaptedUnitPlan saveAdaptation(Long teacherId,
                                           Long unitPlanId,
                                           Long studentProfileId,
                                           String preferredLanguage,
                                           ParsedAdaptation parsed) throws JsonProcessingException {
        Optional<AdaptedUnitPlan> existing = adaptedUnitPlanRepository
                .findByUnitPlanIdAndStudentProfileIdAndPreferredLanguageAndTeacherId(
                        unitPlanId, studentProfileId, preferredLanguage, teacherId);
        if (existing.isPresent()) {
            AdaptedUnitPlan entity = existing.get();
            entity.setAdaptationSummary(parsed.adaptationSummary());
            entity.setAdaptedOverview(parsed.adaptedOverview());
            entity.setAdaptedActivitiesJson(objectMapper.writeValueAsString(parsed.adaptedActivities()));
            entity.setAdaptedAssessmentsJson(objectMapper.writeValueAsString(parsed.adaptedAssessments()));
            entity.setGeneralRecommendationsJson(objectMapper.writeValueAsString(parsed.generalRecommendations()));
            return adaptedUnitPlanRepository.save(entity);
        }
        AdaptedUnitPlan entity = new AdaptedUnitPlan();
        entity.setTeacherId(teacherId);
        entity.setUnitPlanId(unitPlanId);
        entity.setStudentProfileId(studentProfileId);
        entity.setPreferredLanguage(preferredLanguage);
        entity.setAdaptationSummary(parsed.adaptationSummary());
        entity.setAdaptedOverview(parsed.adaptedOverview());
        entity.setAdaptedActivitiesJson(objectMapper.writeValueAsString(parsed.adaptedActivities()));
        entity.setAdaptedAssessmentsJson(objectMapper.writeValueAsString(parsed.adaptedAssessments()));
        entity.setGeneralRecommendationsJson(objectMapper.writeValueAsString(parsed.generalRecommendations()));
        return adaptedUnitPlanRepository.save(entity);
    }

    private AdaptedUnitPlanResponse mapEntityToResponse(AdaptedUnitPlan entity,
                                                        String studentName,
                                                        String errorMessage,
                                                        ResolvedModel resolvedModel) {
        String modelUsed = resolvedModel != null ? resolvedModel.modelId() : null;
        String modelRole = resolvedModel != null ? resolvedModel.role() : null;
        return new AdaptedUnitPlanResponse(
                entity.getId(),
                entity.getUnitPlanId(),
                entity.getStudentProfileId(),
                studentName,
                entity.getPreferredLanguage(),
                entity.getAdaptationSummary(),
                entity.getAdaptedOverview(),
                deserializeActivities(entity.getAdaptedActivitiesJson()),
                deserializeAssessments(entity.getAdaptedAssessmentsJson()),
                deserializeRecommendations(entity.getGeneralRecommendationsJson()),
                errorMessage,
                entity.getCreatedAt(),
                modelUsed,
                modelRole
        );
    }

    private List<AdaptedActivity> deserializeActivities(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, AdaptedActivity.class);
            List<AdaptedActivity> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<AdaptedAssessment> deserializeAssessments(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, AdaptedAssessment.class);
            List<AdaptedAssessment> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<String> deserializeRecommendations(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, String.class);
            List<String> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private ParsedAdaptation parseModelResponse(String response) throws JsonProcessingException {
        if (response == null || response.isBlank()) {
            throw new JsonProcessingException("Empty response from model") {
            };
        }
        String cleaned = stripCodeFences(response);
        ModelResponse model = objectMapper.readValue(cleaned, ModelResponse.class);
        ParsedAdaptation parsed = new ParsedAdaptation(
                safeString(model.adaptationSummary()),
                safeString(model.adaptedUnitOverview()),
                mapActivities(model.adaptedActivities()),
                mapAssessments(model.adaptedAssignments()),
                normalizeStringList(model.generalRecommendations())
        );
        return enrichWithQualityMetrics(parsed);
    }

    private ParsedAdaptation enrichWithQualityMetrics(ParsedAdaptation parsed) {
        AdaptationQualityEvaluator.QualityEvaluation quality = AdaptationQualityEvaluator.evaluate(
                parsed.adaptationSummary(),
                parsed.adaptedOverview(),
                parsed.adaptedActivities(),
                parsed.adaptedAssessments(),
                parsed.generalRecommendations()
        );
        List<String> recommendations = new ArrayList<>(parsed.generalRecommendations());
        recommendations.add("Quality score (heuristic): " + quality.scorePercent() + "/100");
        if (!quality.missingDimensions().isEmpty()) {
            recommendations.add("Quality gaps to improve: " + String.join("; ", quality.missingDimensions()));
        }
        return new ParsedAdaptation(
                parsed.adaptationSummary(),
                parsed.adaptedOverview(),
                parsed.adaptedActivities(),
                parsed.adaptedAssessments(),
                recommendations
        );
    }

    private static String stripCodeFences(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        String noPrefix = trimmed.replaceFirst("^```(?:json)?\\s*", "");
        return noPrefix.replaceFirst("\\s*```$", "").trim();
    }

    private List<AdaptedActivity> mapActivities(List<ModelActivity> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .map(a -> new AdaptedActivity(
                        safeString(a.originalActivity()),
                        safeString(a.adaptedVersion()),
                        normalizeStringList(a.supports()),
                        null,
                        null
                ))
                .toList();
    }

    private List<AdaptedAssessment> mapAssessments(List<ModelAssignment> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .map(a -> new AdaptedAssessment(
                        safeString(a.originalAssignment()),
                        safeString(a.adaptedAssignment()),
                        normalizeStringList(a.assessmentAdjustments()),
                        null
                ))
                .toList();
    }

    private static List<String> normalizeStringList(List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String item : input) {
            String value = safeString(item);
            if (!value.isBlank()) {
                cleaned.add(value);
            }
        }
        return cleaned;
    }

    private String buildPrompt(UnitPlan unit, StudentProfile profile, String targetLanguage) {
        String unitJson = unit.getStructuredContentJson();
        if (unitJson == null || unitJson.isBlank()) {
            unitJson = "{\"title\":\"" + escapeJson(unit.getTitle()) + "\",\"sections\":[]}";
        }
        boolean outputGeorgian = "KA".equals(targetLanguage);
        String languageRule = outputGeorgian
                ? "CRITICAL: Write the ENTIRE JSON response in Georgian (ქართული). Every string value (adaptationSummary, adaptedUnitOverview, all activity and assignment fields, all array items) MUST be in Georgian. Do not use English for content."
                : "Write all content in English.";

        return """
                %s

                You will adapt a unit plan for one special-needs student.
                Preserve core learning goals and IB alignment while changing scaffolding, supports, and assessment access.
                Design the adaptation so the learner can follow with minimal confusion, experiences early success,
                and progresses from highly supported work to more independent performance.
                Do not include greetings, sign-offs, or conversational wrappers.
                Start directly with the JSON object and end right after the closing brace.

                Return a JSON object with this exact shape:
                {
                  "adaptationSummary": "string",
                  "adaptedUnitOverview": "string",
                  "adaptedActivities": [
                    {
                      "originalActivity": "string",
                      "adaptedVersion": "string",
                      "supports": ["string"]
                    }
                  ],
                  "adaptedAssignments": [
                    {
                      "originalAssignment": "string",
                      "adaptedAssignment": "string",
                      "assessmentAdjustments": ["string"]
                    }
                  ],
                  "generalRecommendations": ["string"]
                }

                Student Profile (sanitized):
                - Condition: %s
                - Program: %s
                - Grade/Year: %s
                - Strengths: %s
                - Interests: %s
                - Learning Styles: %s
                - Previous Accommodations: %s
                - Notes for AI: %s

                Condition-specific guidance:
                %s
                
                ADAPTATION QUALITY RUBRIC (MUST SATISFY):
                - Fit to learner profile and realistic classroom functioning.
                - Manageable cognitive load with explicit, chunked steps.
                - Strong scaffolding and gradual release of responsibility.
                - Emotional safety and self-efficacy support.
                - Motivation/relevance linked to student interests.
                - Cultural and linguistic accessibility.
                - Learning-goal and assessment alignment.
                
                Silently self-check and revise before producing final JSON.

                Unit Plan Structured JSON:
                %s
                """.formatted(
                languageRule,
                safeString(profile.getPrimaryCondition()),
                safeString(profile.getProgram()),
                safeString(profile.getGradeYear()),
                safeString(profile.getStrengths()),
                safeString(profile.getInterests()),
                safeString(profile.getLearningStyles()),
                safeString(profile.getAccommodations()),
                safeString(profile.getNotesForAi()),
                conditionSpecificGuidelines(profile.getPrimaryCondition()),
                unitJson
        );
    }

    private static String normalizeLanguage(String requestLanguage, String profileLanguage) {
        String candidate = requestLanguage;
        if (candidate == null || candidate.isBlank()) {
            candidate = profileLanguage;
        }
        if (candidate == null || candidate.isBlank()) {
            return "EN";
        }
        String normalized = candidate.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "EN", "KA", "MIXED" -> normalized;
            default -> "EN";
        };
    }

    private static String conditionSpecificGuidelines(String condition) {
        if (condition == null) {
            return """
                    - Use clear chunked steps.
                    - Provide visual and language scaffolds.
                    - Offer flexible assessment formats.
                    """;
        }
        String value = condition.toUpperCase(Locale.ROOT);
        if (value.contains("ADHD")) {
            return """
                    - Chunk tasks and include short breaks.
                    - Keep instructions concise and explicit.
                    - Add movement opportunities and check-ins.
                    - Provide executive-function supports (timers, checklists).
                    """;
        }
        if (value.contains("AUTISM")) {
            return """
                    - Use predictable routines and explicit instructions.
                    - Include visual schedules and organizers.
                    - Reduce sensory overload where possible.
                    - Connect to student interests when appropriate.
                    """;
        }
        if (value.contains("DYSLEXIA")) {
            return """
                    - Use multi-modal instruction and reduced reading load.
                    - Offer alternative response formats.
                    - Include assistive technology suggestions.
                    - Provide extended time as needed.
                    """;
        }
        return """
                - Keep learning goals intact and adjust access/support.
                - Use clear chunked directions.
                - Include practical scaffold strategies.
                - Suggest realistic classroom accommodations.
                """;
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeErrorMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static CustomPromptVerificationReport verificationReportWithModel(
            CustomPromptVerificationReport report,
            ResolvedModel resolvedModel
    ) {
        if (report == null || resolvedModel == null) {
            return report;
        }
        return report.withModelMetadata(resolvedModel.modelId(), resolvedModel.role());
    }

    private CustomPromptResponse readCachedCustomPrompt(String key) {
        if (customPromptCacheTtlMs <= 0 || key == null) {
            return null;
        }
        CachedCustomPromptResult cached = customPromptCache.get(key);
        if (cached == null) {
            return null;
        }
        if (cached.expiresAtMs() < System.currentTimeMillis()) {
            customPromptCache.remove(key);
            return null;
        }
        return cached.response();
    }

    private void writeCachedCustomPrompt(String key, CustomPromptResponse response) {
        if (customPromptCacheTtlMs <= 0 || key == null || response == null) {
            return;
        }
        customPromptCache.put(key, new CachedCustomPromptResult(
                response,
                System.currentTimeMillis() + customPromptCacheTtlMs
        ));
    }

    private String buildCustomPromptCacheKey(Long profileId,
                                             String normalizedLanguage,
                                             String normalizedCreativityMode,
                                             String modelId,
                                             String materialForOrchestrator,
                                             String taskPrompt) {
        return safeString(profileId == null ? "none" : String.valueOf(profileId))
                + "|" + safeString(normalizedLanguage)
                + "|" + safeString(normalizedCreativityMode)
                + "|" + safeString(modelId)
                + "|" + sha256Hex(safeString(materialForOrchestrator))
                + "|" + sha256Hex(safeString(taskPrompt));
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private static String normalizeCreativityMode(String creativityMode) {
        String mode = safeString(creativityMode).toLowerCase(Locale.ROOT);
        if ("creative".equals(mode)) {
            return "creative";
        }
        if ("balanced".equals(mode)) {
            return "balanced";
        }
        return "strict";
    }

    private record ParsedAdaptation(
            String adaptationSummary,
            String adaptedOverview,
            List<AdaptedActivity> adaptedActivities,
            List<AdaptedAssessment> adaptedAssessments,
            List<String> generalRecommendations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelResponse(
            String adaptationSummary,
            String adaptedUnitOverview,
            List<ModelActivity> adaptedActivities,
            List<ModelAssignment> adaptedAssignments,
            List<String> generalRecommendations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelActivity(
            String originalActivity,
            String adaptedVersion,
            List<String> supports
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelAssignment(
            String originalAssignment,
            String adaptedAssignment,
            List<String> assessmentAdjustments
    ) {
    }

    private record CachedCustomPromptResult(
            CustomPromptResponse response,
            long expiresAtMs
    ) {
    }
}
/*
package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedUnitPlanResponse;
import com.newton.teacher_helper.student.StudentProfile;
import com.newton.teacher_helper.student.StudentProfileRepository;
import com.newton.teacher_helper.unit.UnitPlan;
import com.newton.teacher_helper.user.User;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AdaptationService {

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final AdaptedUnitPlanRepository adaptedUnitPlanRepository;
    private final StudentProfileRepository studentProfileRepository;

    public AdaptationService(ChatClient.Builder chatClientBuilder,
                             ObjectMapper objectMapper,
                             AdaptedUnitPlanRepository adaptedUnitPlanRepository,
                             StudentProfileRepository studentProfileRepository) {
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.adaptedUnitPlanRepository = adaptedUnitPlanRepository;
        this.studentProfileRepository = studentProfileRepository;
    }

    public AdaptedUnitPlanResponse adaptForStudent(User user, UnitPlan unit, StudentProfile profile, String preferredLanguage) {
        String normalizedLanguage = normalizeLanguage(preferredLanguage, profile.getPreferredLanguage());
        String prompt = buildPrompt(unit, profile, normalizedLanguage);

        try {
            String response = chatClient.prompt()
                    .system("""
                            You are an expert in inclusive education and IB curriculum design.
                            Return strictly valid JSON only.
                            Do not include markdown, code fences, or extra commentary.
                            """)
                    .user(prompt)
                    .call()
                    .content();

            ParsedAdaptation parsed = parseModelResponse(response);
            AdaptedUnitPlan saved = saveAdaptation(user.getId(), unit.getId(), profile.getId(), normalizedLanguage, parsed);
            return mapEntityToResponse(saved, profile.getStudentName(), null);
        } catch (Exception ex) {
            return new AdaptedUnitPlanResponse(
                    null,
                    unit.getId(),
                    profile.getId(),
                    profile.getStudentName(),
                    normalizedLanguage,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    "Gemini generation failed: " + safeErrorMessage(ex),
                    null
            );
        }
    }

    public List<AdaptedUnitPlanResponse> getAdaptationsForUnit(User user, Long unitPlanId) {
        List<AdaptedUnitPlan> adaptations = adaptedUnitPlanRepository.findByUnitPlanIdAndTeacherId(unitPlanId, user.getId());
        Map<Long, String> studentNamesById = studentProfileRepository.findByTeacherId(user.getId()).stream()
                .collect(Collectors.toMap(StudentProfile::getId, StudentProfile::getStudentName));
        return adaptations.stream()
                .map(adaptation -> mapEntityToResponse(
                        adaptation,
                        studentNamesById.get(adaptation.getStudentProfileId()),
                        null
                ))
                .toList();
    }

    public Optional<AdaptedUnitPlanResponse> getAdaptation(User user, Long adaptationId) {
        return adaptedUnitPlanRepository.findById(adaptationId)
                .filter(adaptation -> adaptation.getTeacherId().equals(user.getId()))
                .map(adaptation -> {
                    String studentName = studentProfileRepository.findById(adaptation.getStudentProfileId())
                            .filter(p -> p.getTeacherId().equals(user.getId()))
                            .map(StudentProfile::getStudentName)
                            .orElse(null);
                    return mapEntityToResponse(adaptation, studentName, null);
                });
    }

    public boolean deleteAdaptation(User user, Long adaptationId) {
        Optional<AdaptedUnitPlan> existing = adaptedUnitPlanRepository.findById(adaptationId)
                .filter(adaptation -> adaptation.getTeacherId().equals(user.getId()));
        if (existing.isEmpty()) {
            return false;
        }
        adaptedUnitPlanRepository.delete(existing.get());
        return true;
    }

    private AdaptedUnitPlan saveAdaptation(Long teacherId,
                                           Long unitPlanId,
                                           Long studentProfileId,
                                           String preferredLanguage,
                                           ParsedAdaptation parsed) throws JsonProcessingException {
        Optional<AdaptedUnitPlan> existing = adaptedUnitPlanRepository
                .findByUnitPlanIdAndStudentProfileIdAndPreferredLanguageAndTeacherId(
                        unitPlanId, studentProfileId, preferredLanguage, teacherId);
        if (existing.isPresent()) {
            AdaptedUnitPlan entity = existing.get();
            entity.setAdaptationSummary(parsed.adaptationSummary());
            entity.setAdaptedOverview(parsed.adaptedOverview());
            entity.setAdaptedActivitiesJson(objectMapper.writeValueAsString(parsed.adaptedActivities()));
            entity.setAdaptedAssessmentsJson(objectMapper.writeValueAsString(parsed.adaptedAssessments()));
            entity.setGeneralRecommendationsJson(objectMapper.writeValueAsString(parsed.generalRecommendations()));
            return adaptedUnitPlanRepository.save(entity);
        }
        AdaptedUnitPlan entity = new AdaptedUnitPlan();
        entity.setTeacherId(teacherId);
        entity.setUnitPlanId(unitPlanId);
        entity.setStudentProfileId(studentProfileId);
        entity.setPreferredLanguage(preferredLanguage);
        entity.setAdaptationSummary(parsed.adaptationSummary());
        entity.setAdaptedOverview(parsed.adaptedOverview());
        entity.setAdaptedActivitiesJson(objectMapper.writeValueAsString(parsed.adaptedActivities()));
        entity.setAdaptedAssessmentsJson(objectMapper.writeValueAsString(parsed.adaptedAssessments()));
        entity.setGeneralRecommendationsJson(objectMapper.writeValueAsString(parsed.generalRecommendations()));
        return adaptedUnitPlanRepository.save(entity);
    }

    private AdaptedUnitPlanResponse mapEntityToResponse(AdaptedUnitPlan entity, String studentName, String errorMessage) {
        List<AdaptedActivity> activities = deserializeActivities(entity.getAdaptedActivitiesJson());
        List<AdaptedAssessment> assessments = deserializeAssessments(entity.getAdaptedAssessmentsJson());
        List<String> recommendations = deserializeRecommendations(entity.getGeneralRecommendationsJson());

        return new AdaptedUnitPlanResponse(
                entity.getId(),
                entity.getUnitPlanId(),
                entity.getStudentProfileId(),
                studentName,
                entity.getPreferredLanguage(),
                entity.getAdaptationSummary(),
                entity.getAdaptedOverview(),
                activities,
                assessments,
                recommendations,
                errorMessage,
                entity.getCreatedAt()
        );
    }

    private List<AdaptedActivity> deserializeActivities(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, AdaptedActivity.class);
            List<AdaptedActivity> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<AdaptedAssessment> deserializeAssessments(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, AdaptedAssessment.class);
            List<AdaptedAssessment> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<String> deserializeRecommendations(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, String.class);
            List<String> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private ParsedAdaptation parseModelResponse(String response) throws JsonProcessingException {
        if (response == null || response.isBlank()) {
            throw new JsonProcessingException("Empty response from model") {
            };
        }
        String cleaned = stripCodeFences(response);
        ModelResponse model = objectMapper.readValue(cleaned, ModelResponse.class);
        List<AdaptedActivity> activities = mapActivities(model.adaptedActivities());
        List<AdaptedAssessment> assessments = mapAssessments(model.adaptedAssignments());
        List<String> recommendations = normalizeStringList(model.generalRecommendations());
        return new ParsedAdaptation(
                safeString(model.adaptationSummary()),
                safeString(model.adaptedUnitOverview()),
                activities,
                assessments,
                recommendations
        );
    }

    private static String stripCodeFences(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        String noPrefix = trimmed.replaceFirst("^```(?:json)?\\s*", "");
        return noPrefix.replaceFirst("\\s*```$", "").trim();
    }

    private List<AdaptedActivity> mapActivities(List<ModelActivity> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .map(a -> new AdaptedActivity(
                        safeString(a.originalActivity()),
                        safeString(a.adaptedVersion()),
                        normalizeStringList(a.supports()),
                        null,
                        null
                ))
                .toList();
    }

    private List<AdaptedAssessment> mapAssessments(List<ModelAssignment> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .map(a -> new AdaptedAssessment(
                        safeString(a.originalAssignment()),
                        safeString(a.adaptedAssignment()),
                        normalizeStringList(a.assessmentAdjustments()),
                        null
                ))
                .toList();
    }

    private static List<String> normalizeStringList(List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String item : input) {
            String value = safeString(item);
            if (!value.isBlank()) {
                cleaned.add(value);
            }
        }
        return cleaned;
    }

    private String buildPrompt(UnitPlan unit, StudentProfile profile, String targetLanguage) {
        String unitJson = unit.getStructuredContentJson();
        if (unitJson == null || unitJson.isBlank()) {
            unitJson = "{\"title\":\"" + escapeJson(unit.getTitle()) + "\",\"sections\":[]}";
        }

        boolean outputGeorgian = "KA".equals(targetLanguage);
        String languageRule = outputGeorgian
                ? "CRITICAL: Write the ENTIRE JSON response in Georgian (ქართული). Every string value (adaptationSummary, adaptedUnitOverview, all activity and assignment fields, all array items) MUST be in Georgian. Do not use English for content."
                : "Write all content in English.";

        String conditionGuidelines = conditionSpecificGuidelines(profile.getPrimaryCondition());

        return """
                %s

                You will adapt a unit plan for one special-needs student.
                Preserve core learning goals and IB alignment while changing scaffolding, supports, and assessment access.

                Return a JSON object with this exact shape:
                {
                  "adaptationSummary": "string",
                  "adaptedUnitOverview": "string",
                  "adaptedActivities": [
                    {
                      "originalActivity": "string",
                      "adaptedVersion": "string",
                      "supports": ["string"]
                    }
                  ],
                  "adaptedAssignments": [
                    {
                      "originalAssignment": "string",
                      "adaptedAssignment": "string",
                      "assessmentAdjustments": ["string"]
                    }
                  ],
                  "generalRecommendations": ["string"]
                }

                Student Profile (sanitized):
                - Condition: %s
                - Program: %s
                - Grade/Year: %s
                - Strengths: %s
                - Interests: %s
                - Learning Styles: %s
                - Previous Accommodations: %s
                - Notes for AI: %s

                Condition-specific guidance:
                %s

                Unit Plan Structured JSON:
                %s
                """.formatted(
                languageRule,
                safeString(profile.getPrimaryCondition()),
                safeString(profile.getProgram()),
                safeString(profile.getGradeYear()),
                safeString(profile.getStrengths()),
                safeString(profile.getInterests()),
                safeString(profile.getLearningStyles()),
                safeString(profile.getAccommodations()),
                safeString(profile.getNotesForAi()),
                conditionGuidelines,
                unitJson
        );
    }

    private static String normalizeLanguage(String requestLanguage, String profileLanguage) {
        String candidate = requestLanguage;
        if (candidate == null || candidate.isBlank()) {
            candidate = profileLanguage;
        }
        if (candidate == null || candidate.isBlank()) {
            return "EN";
        }
        String normalized = candidate.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "EN", "KA", "MIXED" -> normalized;
            default -> "EN";
        };
    }

    private static String conditionSpecificGuidelines(String condition) {
        if (condition == null) {
            return """
                    - Use clear chunked steps.
                    - Provide visual and language scaffolds.
                    - Offer flexible assessment formats.
                    """;
        }
        String value = condition.toUpperCase(Locale.ROOT);
        if (value.contains("ADHD")) {
            return """
                    - Chunk tasks and include short breaks.
                    - Keep instructions concise and explicit.
                    - Add movement opportunities and check-ins.
                    - Provide executive-function supports (timers, checklists).
                    """;
        }
        if (value.contains("AUTISM")) {
            return """
                    - Use predictable routines and explicit instructions.
                    - Include visual schedules and organizers.
                    - Reduce sensory overload where possible.
                    - Connect to student interests when appropriate.
                    """;
        }
        if (value.contains("DYSLEXIA")) {
            return """
                    - Use multi-modal instruction and reduced reading load.
                    - Offer alternative response formats.
                    - Include assistive technology suggestions.
                    - Provide extended time as needed.
                    """;
        }
        return """
                - Keep learning goals intact and adjust access/support.
                - Use clear chunked directions.
                - Include practical scaffold strategies.
                - Suggest realistic classroom accommodations.
                """;
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeErrorMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record ParsedAdaptation(
            String adaptationSummary,
            String adaptedOverview,
            List<AdaptedActivity> adaptedActivities,
            List<AdaptedAssessment> adaptedAssessments,
            List<String> generalRecommendations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelResponse(
            String adaptationSummary,
            String adaptedUnitOverview,
            List<ModelActivity> adaptedActivities,
            List<ModelAssignment> adaptedAssignments,
            List<String> generalRecommendations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelActivity(
            String originalActivity,
            String adaptedVersion,
            List<String> supports
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelAssignment(
            String originalAssignment,
            String adaptedAssignment,
            List<String> assessmentAdjustments
    ) {
    }
}
*/
/*
package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedUnitPlanResponse;
import com.newton.teacher_helper.student.StudentProfile;
import com.newton.teacher_helper.student.StudentProfileRepository;
import com.newton.teacher_helper.unit.UnitPlan;
import com.newton.teacher_helper.user.User;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AdaptationService {

    private final ChatClient chatClient;
    private final ObjectMapper objectMapper;
    private final AdaptedUnitPlanRepository adaptedUnitPlanRepository;
    private final StudentProfileRepository studentProfileRepository;

    public AdaptationService(ChatClient.Builder chatClientBuilder,
                             ObjectMapper objectMapper,
                             AdaptedUnitPlanRepository adaptedUnitPlanRepository,
                             StudentProfileRepository studentProfileRepository) {
        this.chatClient = chatClientBuilder.build();
        this.objectMapper = objectMapper;
        this.adaptedUnitPlanRepository = adaptedUnitPlanRepository;
        this.studentProfileRepository = studentProfileRepository;
    }

    public AdaptedUnitPlanResponse adaptForStudent(User user, UnitPlan unit, StudentProfile profile, String preferredLanguage) {
        String normalizedLanguage = normalizeLanguage(preferredLanguage, profile.getPreferredLanguage());
        String prompt = buildPrompt(unit, profile, normalizedLanguage);

        try {
            String response = chatClient.prompt()
                    .system("""
                            You are an expert in inclusive education and IB curriculum design.
                            Return strictly valid JSON only.
                            Do not include markdown, code fences, or extra commentary.
                            """)
                    .user(prompt)
                    .call()
                    .content();

            ParsedAdaptation parsed = parseModelResponse(response);
            AdaptedUnitPlan saved = saveAdaptation(user.getId(), unit.getId(), profile.getId(), normalizedLanguage, parsed);
            return mapEntityToResponse(saved, profile.getStudentName(), null);
        } catch (Exception ex) {
            return new AdaptedUnitPlanResponse(
                    null,
                    unit.getId(),
                    profile.getId(),
                    profile.getStudentName(),
                    normalizedLanguage,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    "Gemini generation failed: " + safeErrorMessage(ex),
                    null
            );
        }
    }

    public List<AdaptedUnitPlanResponse> getAdaptationsForUnit(User user, Long unitPlanId) {
        List<AdaptedUnitPlan> adaptations = adaptedUnitPlanRepository.findByUnitPlanIdAndTeacherId(unitPlanId, user.getId());
        Map<Long, String> studentNamesById = studentProfileRepository.findByTeacherId(user.getId()).stream()
                .collect(Collectors.toMap(StudentProfile::getId, StudentProfile::getStudentName));
        return adaptations.stream()
                .map(adaptation -> mapEntityToResponse(
                        adaptation,
                        studentNamesById.get(adaptation.getStudentProfileId()),
                        null
                ))
                .toList();
    }

    public Optional<AdaptedUnitPlanResponse> getAdaptation(User user, Long adaptationId) {
        return adaptedUnitPlanRepository.findById(adaptationId)
                .filter(adaptation -> adaptation.getTeacherId().equals(user.getId()))
                .map(adaptation -> {
                    String studentName = studentProfileRepository.findById(adaptation.getStudentProfileId())
                            .filter(p -> p.getTeacherId().equals(user.getId()))
                            .map(StudentProfile::getStudentName)
                            .orElse(null);
                    return mapEntityToResponse(adaptation, studentName, null);
                });
    }

    public boolean deleteAdaptation(User user, Long adaptationId) {
        Optional<AdaptedUnitPlan> existing = adaptedUnitPlanRepository.findById(adaptationId)
                .filter(adaptation -> adaptation.getTeacherId().equals(user.getId()));
        if (existing.isEmpty()) {
            return false;
        }
        adaptedUnitPlanRepository.delete(existing.get());
        return true;
    }

    private AdaptedUnitPlan saveAdaptation(Long teacherId,
                                           Long unitPlanId,
                                           Long studentProfileId,
                                           String preferredLanguage,
                                           ParsedAdaptation parsed) throws JsonProcessingException {
        Optional<AdaptedUnitPlan> existing = adaptedUnitPlanRepository
                .findByUnitPlanIdAndStudentProfileIdAndPreferredLanguageAndTeacherId(
                        unitPlanId, studentProfileId, preferredLanguage, teacherId);
        if (existing.isPresent()) {
            AdaptedUnitPlan entity = existing.get();
            entity.setAdaptationSummary(parsed.adaptationSummary());
            entity.setAdaptedOverview(parsed.adaptedOverview());
            entity.setAdaptedActivitiesJson(objectMapper.writeValueAsString(parsed.adaptedActivities()));
            entity.setAdaptedAssessmentsJson(objectMapper.writeValueAsString(parsed.adaptedAssessments()));
            entity.setGeneralRecommendationsJson(objectMapper.writeValueAsString(parsed.generalRecommendations()));
            return adaptedUnitPlanRepository.save(entity);
        }
        AdaptedUnitPlan entity = new AdaptedUnitPlan();
        entity.setTeacherId(teacherId);
        entity.setUnitPlanId(unitPlanId);
        entity.setStudentProfileId(studentProfileId);
        entity.setPreferredLanguage(preferredLanguage);
        entity.setAdaptationSummary(parsed.adaptationSummary());
        entity.setAdaptedOverview(parsed.adaptedOverview());
        entity.setAdaptedActivitiesJson(objectMapper.writeValueAsString(parsed.adaptedActivities()));
        entity.setAdaptedAssessmentsJson(objectMapper.writeValueAsString(parsed.adaptedAssessments()));
        entity.setGeneralRecommendationsJson(objectMapper.writeValueAsString(parsed.generalRecommendations()));
        return adaptedUnitPlanRepository.save(entity);
    }

    private AdaptedUnitPlanResponse mapEntityToResponse(AdaptedUnitPlan entity, String studentName, String errorMessage) {
        List<AdaptedActivity> activities = deserializeActivities(entity.getAdaptedActivitiesJson());
        List<AdaptedAssessment> assessments = deserializeAssessments(entity.getAdaptedAssessmentsJson());
        List<String> recommendations = deserializeRecommendations(entity.getGeneralRecommendationsJson());

        return new AdaptedUnitPlanResponse(
                entity.getId(),
                entity.getUnitPlanId(),
                entity.getStudentProfileId(),
                studentName,
                entity.getPreferredLanguage(),
                entity.getAdaptationSummary(),
                entity.getAdaptedOverview(),
                activities,
                assessments,
                recommendations,
                errorMessage,
                entity.getCreatedAt()
        );
    }

    private List<AdaptedActivity> deserializeActivities(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, AdaptedActivity.class);
            List<AdaptedActivity> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<AdaptedAssessment> deserializeAssessments(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, AdaptedAssessment.class);
            List<AdaptedAssessment> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private List<String> deserializeRecommendations(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            var type = objectMapper.getTypeFactory().constructCollectionType(List.class, String.class);
            List<String> value = objectMapper.readValue(raw, type);
            return value != null ? value : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private ParsedAdaptation parseModelResponse(String response) throws JsonProcessingException {
        if (response == null || response.isBlank()) {
            throw new JsonProcessingException("Empty response from model") {
            };
        }
        String cleaned = stripCodeFences(response);
        ModelResponse model = objectMapper.readValue(cleaned, ModelResponse.class);
        List<AdaptedActivity> activities = mapActivities(model.adaptedActivities());
        List<AdaptedAssessment> assessments = mapAssessments(model.adaptedAssignments());
        List<String> recommendations = normalizeStringList(model.generalRecommendations());
        return new ParsedAdaptation(
                safeString(model.adaptationSummary()),
                safeString(model.adaptedUnitOverview()),
                activities,
                assessments,
                recommendations
        );
    }

    private static String stripCodeFences(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        String noPrefix = trimmed.replaceFirst("^```(?:json)?\\s*", "");
        return noPrefix.replaceFirst("\\s*```$", "").trim();
    }

    private List<AdaptedActivity> mapActivities(List<ModelActivity> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .map(a -> new AdaptedActivity(
                        safeString(a.originalActivity()),
                        safeString(a.adaptedVersion()),
                        normalizeStringList(a.supports()),
                        null,
                        null
                ))
                .toList();
    }

    private List<AdaptedAssessment> mapAssessments(List<ModelAssignment> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .map(a -> new AdaptedAssessment(
                        safeString(a.originalAssignment()),
                        safeString(a.adaptedAssignment()),
                        normalizeStringList(a.assessmentAdjustments()),
                        null
                ))
                .toList();
    }

    private static List<String> normalizeStringList(List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String item : input) {
            String value = safeString(item);
            if (!value.isBlank()) {
                cleaned.add(value);
            }
        }
        return cleaned;
    }

    private String buildPrompt(UnitPlan unit, StudentProfile profile, String targetLanguage) {
        String unitJson = unit.getStructuredContentJson();
        if (unitJson == null || unitJson.isBlank()) {
            unitJson = "{\"title\":\"" + escapeJson(unit.getTitle()) + "\",\"sections\":[]}";
        }

        boolean outputGeorgian = "KA".equals(targetLanguage);
        String languageRule = outputGeorgian
                ? "CRITICAL: Write the ENTIRE JSON response in Georgian (ქართული). Every string value (adaptationSummary, adaptedUnitOverview, all activity and assignment fields, all array items) MUST be in Georgian. Do not use English for content."
                : "Write all content in English.";

        String conditionGuidelines = conditionSpecificGuidelines(profile.getPrimaryCondition());

        return """
                %s

                You will adapt a unit plan for one special-needs student.
                Preserve core learning goals and IB alignment while changing scaffolding, supports, and assessment access.

                Return a JSON object with this exact shape:
                {
                  "adaptationSummary": "string",
                  "adaptedUnitOverview": "string",
                  "adaptedActivities": [
                    {
                      "originalActivity": "string",
                      "adaptedVersion": "string",
                      "supports": ["string"]
                    }
                  ],
                  "adaptedAssignments": [
                    {
                      "originalAssignment": "string",
                      "adaptedAssignment": "string",
                      "assessmentAdjustments": ["string"]
                    }
                  ],
                  "generalRecommendations": ["string"]
                }

                Student Profile (sanitized):
                - Condition: %s
                - Program: %s
                - Grade/Year: %s
                - Strengths: %s
                - Interests: %s
                - Learning Styles: %s
                - Previous Accommodations: %s
                - Notes for AI: %s

                Condition-specific guidance:
                %s

                Unit Plan Structured JSON:
                %s
                """.formatted(
                languageRule,
                safeString(profile.getPrimaryCondition()),
                safeString(profile.getProgram()),
                safeString(profile.getGradeYear()),
                safeString(profile.getStrengths()),
                safeString(profile.getInterests()),
                safeString(profile.getLearningStyles()),
                safeString(profile.getAccommodations()),
                safeString(profile.getNotesForAi()),
                conditionGuidelines,
                unitJson
        );
    }

    private static String normalizeLanguage(String requestLanguage, String profileLanguage) {
        String candidate = requestLanguage;
        if (candidate == null || candidate.isBlank()) {
            candidate = profileLanguage;
        }
        if (candidate == null || candidate.isBlank()) {
            return "EN";
        }
        String normalized = candidate.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "EN", "KA", "MIXED" -> normalized;
            default -> "EN";
        };
    }

    private static String conditionSpecificGuidelines(String condition) {
        if (condition == null) {
            return """
                    - Use clear chunked steps.
                    - Provide visual and language scaffolds.
                    - Offer flexible assessment formats.
                    """;
        }
        String value = condition.toUpperCase(Locale.ROOT);
        if (value.contains("ADHD")) {
            return """
                    - Chunk tasks and include short breaks.
                    - Keep instructions concise and explicit.
                    - Add movement opportunities and check-ins.
                    - Provide executive-function supports (timers, checklists).
                    """;
        }
        if (value.contains("AUTISM")) {
            return """
                    - Use predictable routines and explicit instructions.
                    - Include visual schedules and organizers.
                    - Reduce sensory overload where possible.
                    - Connect to student interests when appropriate.
                    """;
        }
        if (value.contains("DYSLEXIA")) {
            return """
                    - Use multi-modal instruction and reduced reading load.
                    - Offer alternative response formats.
                    - Include assistive technology suggestions.
                    - Provide extended time as needed.
                    """;
        }
        return """
                - Keep learning goals intact and adjust access/support.
                - Use clear chunked directions.
                - Include practical scaffold strategies.
                - Suggest realistic classroom accommodations.
                """;
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeErrorMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record ParsedAdaptation(
            String adaptationSummary,
            String adaptedOverview,
            List<AdaptedActivity> adaptedActivities,
            List<AdaptedAssessment> adaptedAssessments,
            List<String> generalRecommendations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelResponse(
            String adaptationSummary,
            String adaptedUnitOverview,
            List<ModelActivity> adaptedActivities,
            List<ModelAssignment> adaptedAssignments,
            List<String> generalRecommendations
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelActivity(
            String originalActivity,
            String adaptedVersion,
            List<String> supports
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ModelAssignment(
            String originalAssignment,
            String adaptedAssignment,
            List<String> assessmentAdjustments
    ) {
    }
}
*/
