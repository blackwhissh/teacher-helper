package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptFeedbackRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptFeedbackResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptVerificationReport;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackApprovalRate;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackAnalyticsResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackDetailResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackListItem;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackNegativeByLanguage;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackNegativeByReasonTag;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackPageResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackReasonTag;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackVerdict;
import com.newton.teacher_helper.student.StudentProfileRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class CustomPromptFeedbackService {
    private final CustomPromptFeedbackRepository repository;
    private final CustomPromptRunRepository customPromptRunRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final ObjectMapper objectMapper;

    public CustomPromptFeedbackService(CustomPromptFeedbackRepository repository,
                                       CustomPromptRunRepository customPromptRunRepository,
                                       StudentProfileRepository studentProfileRepository,
                                       ObjectMapper objectMapper) {
        this.repository = repository;
        this.customPromptRunRepository = customPromptRunRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.objectMapper = objectMapper;
    }

    public CustomPromptFeedbackResponse save(Long teacherId, CustomPromptFeedbackRequest request) {
        validate(request);
        validateStudentProfileOwnership(teacherId, request.studentProfileId());
        CustomPromptRun promptRun = customPromptRunRepository
                .findTopByTeacherIdAndCorrelationIdOrderByCreatedAtDesc(teacherId, safeString(request.correlationId()))
                .orElseThrow(() -> new IllegalArgumentException("Unknown correlationId for this teacher."));
        if (request.studentProfileId() != null && !request.studentProfileId().equals(promptRun.getStudentProfileId())) {
            throw new IllegalArgumentException("studentProfileId does not match the prompt run context.");
        }

        CustomPromptFeedback entity = new CustomPromptFeedback();
        entity.setTeacherId(teacherId);
        entity.setCorrelationId(promptRun.getCorrelationId());
        entity.setStudentProfileId(promptRun.getStudentProfileId());
        entity.setPreferredLanguage(promptRun.getPreferredLanguage());
        entity.setCreativityMode(promptRun.getCreativityMode());
        entity.setPromptVersion(promptRun.getPromptVersion());
        entity.setPromptHash(promptRun.getPromptHash());
        entity.setOutputHash(promptRun.getOutputHash());
        entity.setVerdict(request.verdict().name());
        entity.setReasonTagsJson(toJson(request.reasonTags() == null ? List.of() : request.reasonTags()));
        entity.setCommentText(normalizedComment(request.comment()));
        entity.setVerificationSnapshotJson(toJson(enrichVerificationSnapshot(request.verificationSnapshot(), promptRun)));
        entity.setCreatedAt(Instant.now());

        CustomPromptFeedback saved = repository.save(entity);
        String feedbackId = "fb_" + safeString(saved.getId() == null ? UUID.randomUUID().toString() : saved.getId().toString());
        return new CustomPromptFeedbackResponse(feedbackId, true, "Feedback recorded");
    }

    public void recordPromptRun(Long teacherId, CustomPromptRequest request, CustomPromptResponse response) {
        if (teacherId == null || request == null || response == null) {
            return;
        }
        String correlationId = safeString(response.correlationId());
        if (correlationId.isBlank()) {
            return;
        }
        CustomPromptRun run = new CustomPromptRun();
        run.setTeacherId(teacherId);
        run.setCorrelationId(correlationId);
        run.setStudentProfileId(request.studentProfileId());
        run.setPreferredLanguage(safeString(response.preferredLanguage()));
        run.setCreativityMode(safeString(request.creativityMode()));
        run.setPromptVersion(safeString(response.promptVersion()).isBlank() ? "strict-v2" : safeString(response.promptVersion()));
        run.setPromptHash(sha256LikeHash(safeString(request.taskPrompt())));
        run.setOutputHash(sha256LikeHash(safeString(response.generatedContent())));
        run.setTaskPromptText(safeString(request.taskPrompt()));
        run.setGeneratedContentText(safeString(response.generatedContent()));
        run.setModelUsed(safeString(response.modelUsed()));
        run.setModelRole(safeString(response.modelRole()));
        run.setCreatedAt(Instant.now());
        customPromptRunRepository.save(run);
    }

    public PromptFeedbackAnalyticsResponse getAnalytics() {
        List<PromptFeedbackApprovalRate> approvalRate = repository.findApprovalRateByPromptVersion()
                .stream()
                .map(row -> new PromptFeedbackApprovalRate(
                        safeString(row.getPromptVersion()),
                        row.getTotalFeedback(),
                        row.getGoodCount(),
                        roundPercent(row.getGoodCount(), row.getTotalFeedback())
                ))
                .toList();

        List<PromptFeedbackNegativeByLanguage> negativeByLanguage = repository.findNegativeFeedbackByLanguage()
                .stream()
                .map(row -> new PromptFeedbackNegativeByLanguage(
                        safeString(row.getPreferredLanguage()),
                        row.getNegativeFeedback()
                ))
                .toList();

        List<PromptFeedbackNegativeByReasonTag> byReasonTag = new ArrayList<>();
        for (PromptFeedbackReasonTag reasonTag : PromptFeedbackReasonTag.values()) {
            long count = repository.countNegativeByReasonTag(reasonTag.name());
            byReasonTag.add(new PromptFeedbackNegativeByReasonTag(reasonTag, count));
        }
        byReasonTag.sort(Comparator.comparingLong(PromptFeedbackNegativeByReasonTag::negativeFeedback).reversed());
        return new PromptFeedbackAnalyticsResponse(approvalRate, negativeByLanguage, byReasonTag);
    }

    public List<PromptFeedbackListItem> getFeedbackList(Long teacherId) {
        return repository.findByTeacherIdOrderByCreatedAtDesc(teacherId)
                .stream()
                .map(this::toListItem)
                .toList();
    }

    public PromptFeedbackPageResponse getFeedbackPage(Long teacherId, int page, int size) {
        int normalizedPage = Math.max(page, 0);
        int normalizedSize = Math.min(Math.max(size, 1), 100);
        Page<CustomPromptFeedback> result = repository.findByTeacherIdOrderByCreatedAtDesc(
                teacherId,
                PageRequest.of(normalizedPage, normalizedSize)
        );
        return new PromptFeedbackPageResponse(
                result.getContent().stream().map(this::toListItem).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalPages(),
                result.getTotalElements()
        );
    }

    public PromptFeedbackDetailResponse getFeedbackDetail(Long teacherId, String feedbackId) {
        long entityId = parseFeedbackId(feedbackId);
        CustomPromptFeedback entity = repository.findByIdAndTeacherId(entityId, teacherId)
                .orElseThrow(() -> new IllegalArgumentException("Feedback not found."));
        return toDetailItem(entity);
    }

    private void validate(CustomPromptFeedbackRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Feedback payload is required.");
        }
        if (request.verdict() == PromptFeedbackVerdict.NEEDS_IMPROVEMENT
                && (request.reasonTags() == null || request.reasonTags().isEmpty())) {
            throw new IllegalArgumentException("At least one reason tag is required for NEEDS_IMPROVEMENT.");
        }
        if (!isValidHash(request.promptHash()) || !isValidHash(request.outputHash())) {
            throw new IllegalArgumentException("promptHash/outputHash must use sha256:... format.");
        }
        if (request.reasonTags() != null) {
            for (PromptFeedbackReasonTag tag : request.reasonTags()) {
                if (tag == null) {
                    throw new IllegalArgumentException("Reason tags cannot contain null values.");
                }
            }
        }
    }

    private void validateStudentProfileOwnership(Long teacherId, Long studentProfileId) {
        if (studentProfileId == null) {
            return;
        }
        boolean owned = studentProfileRepository.findById(studentProfileId)
                .map(profile -> profile.getTeacherId().equals(teacherId))
                .orElse(false);
        if (!owned) {
            throw new IllegalArgumentException("studentProfileId is invalid for this teacher.");
        }
    }

    private static String sha256LikeHash(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank()) {
            return "sha256:empty";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("sha256:");
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private static double roundPercent(long numerator, long denominator) {
        if (denominator <= 0L) {
            return 0.0d;
        }
        double raw = (double) numerator * 100.0d / (double) denominator;
        return Math.round(raw * 100.0d) / 100.0d;
    }

    private static boolean isValidHash(String value) {
        String normalized = safeString(value).toLowerCase(Locale.ROOT);
        return normalized.startsWith("sha256:") && normalized.length() > 15;
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return "{\"error\":\"json-serialization-failed\"}";
        }
    }

    private static String normalizedComment(String value) {
        String comment = safeString(value);
        return comment.isBlank() ? null : comment;
    }

    private PromptFeedbackListItem toListItem(CustomPromptFeedback entity) {
        PromptFeedbackVerdict verdict = PromptFeedbackVerdict.valueOf(safeString(entity.getVerdict()));
        CustomPromptRun run = findPromptRun(entity);
        return new PromptFeedbackListItem(
                "fb_" + safeString(entity.getId() == null ? "" : entity.getId().toString()),
                safeString(entity.getCorrelationId()),
                entity.getStudentProfileId(),
                safeString(entity.getPreferredLanguage()),
                safeString(entity.getCreativityMode()),
                safeString(entity.getPromptVersion()),
                verdict,
                parseReasonTags(entity.getReasonTagsJson()),
                normalizedComment(entity.getCommentText()),
                entity.getCreatedAt(),
                run != null ? nullIfBlank(run.getModelUsed()) : null,
                run != null ? nullIfBlank(run.getModelRole()) : null
        );
    }

    private PromptFeedbackDetailResponse toDetailItem(CustomPromptFeedback entity) {
        PromptFeedbackVerdict verdict = PromptFeedbackVerdict.valueOf(safeString(entity.getVerdict()));
        CustomPromptRun run = findPromptRun(entity);
        return new PromptFeedbackDetailResponse(
                "fb_" + safeString(entity.getId() == null ? "" : entity.getId().toString()),
                safeString(entity.getCorrelationId()),
                entity.getStudentProfileId(),
                safeString(entity.getPreferredLanguage()),
                safeString(entity.getCreativityMode()),
                safeString(entity.getPromptVersion()),
                verdict,
                parseReasonTags(entity.getReasonTagsJson()),
                normalizedComment(entity.getCommentText()),
                run != null ? safeString(run.getTaskPromptText()) : "",
                run != null ? safeString(run.getGeneratedContentText()) : "",
                safeString(entity.getVerificationSnapshotJson()),
                entity.getCreatedAt(),
                run != null ? nullIfBlank(run.getModelUsed()) : null,
                run != null ? nullIfBlank(run.getModelRole()) : null
        );
    }

    private CustomPromptRun findPromptRun(CustomPromptFeedback entity) {
        return customPromptRunRepository
                .findTopByTeacherIdAndCorrelationIdOrderByCreatedAtDesc(
                        entity.getTeacherId(),
                        safeString(entity.getCorrelationId())
                )
                .orElse(null);
    }

    private CustomPromptVerificationReport enrichVerificationSnapshot(
            CustomPromptVerificationReport snapshot,
            CustomPromptRun promptRun
    ) {
        if (snapshot == null) {
            return null;
        }
        if (!safeString(snapshot.modelUsed()).isBlank()) {
            return snapshot;
        }
        if (promptRun == null || safeString(promptRun.getModelUsed()).isBlank()) {
            return snapshot;
        }
        return snapshot.withModelMetadata(promptRun.getModelUsed(), promptRun.getModelRole());
    }

    private static String nullIfBlank(String value) {
        String normalized = safeString(value);
        return normalized.isBlank() ? null : normalized;
    }

    private List<PromptFeedbackReasonTag> parseReasonTags(String reasonTagsJson) {
        if (reasonTagsJson == null || reasonTagsJson.isBlank()) {
            return List.of();
        }
        try {
            var listType = objectMapper.getTypeFactory().constructCollectionType(List.class, String.class);
            List<String> values = objectMapper.readValue(reasonTagsJson, listType);
            if (values == null || values.isEmpty()) {
                return List.of();
            }
            List<PromptFeedbackReasonTag> tags = new ArrayList<>();
            for (String value : values) {
                String normalized = safeString(value);
                if (!normalized.isBlank()) {
                    tags.add(PromptFeedbackReasonTag.valueOf(normalized));
                }
            }
            return tags;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    private static long parseFeedbackId(String feedbackId) {
        String normalized = safeString(feedbackId);
        String idPart = normalized.startsWith("fb_") ? normalized.substring(3) : normalized;
        try {
            return Long.parseLong(idPart);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid feedbackId.");
        }
    }
}
