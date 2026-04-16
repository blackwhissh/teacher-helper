package com.newton.teacher_helper.adaptation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "custom_prompt_feedback")
public class CustomPromptFeedback {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "correlation_id", nullable = false, length = 120)
    private String correlationId;

    @Column(name = "student_profile_id")
    private Long studentProfileId;

    @Column(name = "preferred_language", length = 10)
    private String preferredLanguage;

    @Column(name = "creativity_mode", length = 20)
    private String creativityMode;

    @Column(name = "prompt_version", nullable = false, length = 60)
    private String promptVersion;

    @Column(name = "prompt_hash", nullable = false, length = 120)
    private String promptHash;

    @Column(name = "output_hash", nullable = false, length = 120)
    private String outputHash;

    @Column(name = "verdict", nullable = false, length = 40)
    private String verdict;

    @Column(name = "reason_tags_json", columnDefinition = "text")
    private String reasonTagsJson;

    @Column(name = "comment_text", columnDefinition = "text")
    private String commentText;

    @Column(name = "verification_snapshot_json", columnDefinition = "text")
    private String verificationSnapshotJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public Long getStudentProfileId() {
        return studentProfileId;
    }

    public void setStudentProfileId(Long studentProfileId) {
        this.studentProfileId = studentProfileId;
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getCreativityMode() {
        return creativityMode;
    }

    public void setCreativityMode(String creativityMode) {
        this.creativityMode = creativityMode;
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public void setPromptVersion(String promptVersion) {
        this.promptVersion = promptVersion;
    }

    public String getPromptHash() {
        return promptHash;
    }

    public void setPromptHash(String promptHash) {
        this.promptHash = promptHash;
    }

    public String getOutputHash() {
        return outputHash;
    }

    public void setOutputHash(String outputHash) {
        this.outputHash = outputHash;
    }

    public String getVerdict() {
        return verdict;
    }

    public void setVerdict(String verdict) {
        this.verdict = verdict;
    }

    public String getReasonTagsJson() {
        return reasonTagsJson;
    }

    public void setReasonTagsJson(String reasonTagsJson) {
        this.reasonTagsJson = reasonTagsJson;
    }

    public String getCommentText() {
        return commentText;
    }

    public void setCommentText(String commentText) {
        this.commentText = commentText;
    }

    public String getVerificationSnapshotJson() {
        return verificationSnapshotJson;
    }

    public void setVerificationSnapshotJson(String verificationSnapshotJson) {
        this.verificationSnapshotJson = verificationSnapshotJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
