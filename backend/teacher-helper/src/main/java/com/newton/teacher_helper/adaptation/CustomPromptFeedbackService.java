package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptFeedbackRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptFeedbackResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackReasonTag;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackVerdict;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class CustomPromptFeedbackService {
    private final CustomPromptFeedbackRepository repository;
    private final ObjectMapper objectMapper;

    public CustomPromptFeedbackService(CustomPromptFeedbackRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public CustomPromptFeedbackResponse save(Long teacherId, CustomPromptFeedbackRequest request) {
        validate(request);
        CustomPromptFeedback entity = new CustomPromptFeedback();
        entity.setTeacherId(teacherId);
        entity.setCorrelationId(safeString(request.correlationId()));
        entity.setStudentProfileId(request.studentProfileId());
        entity.setPreferredLanguage(safeString(request.preferredLanguage()));
        entity.setCreativityMode(safeString(request.creativityMode()));
        entity.setPromptVersion(safeString(request.promptVersion()));
        entity.setPromptHash(safeString(request.promptHash()));
        entity.setOutputHash(safeString(request.outputHash()));
        entity.setVerdict(request.verdict().name());
        entity.setReasonTagsJson(toJson(request.reasonTags() == null ? List.of() : request.reasonTags()));
        entity.setCommentText(normalizedComment(request.comment()));
        entity.setVerificationSnapshotJson(toJson(request.verificationSnapshot()));
        entity.setCreatedAt(request.createdAt() == null ? Instant.now() : request.createdAt());

        CustomPromptFeedback saved = repository.save(entity);
        String feedbackId = "fb_" + safeString(saved.getId() == null ? UUID.randomUUID().toString() : saved.getId().toString());
        return new CustomPromptFeedbackResponse(feedbackId, true, "Feedback recorded");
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

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }
}
