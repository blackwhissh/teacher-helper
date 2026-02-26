package com.newton.teacher_helper.adaptation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Entity
@Table(name = "adapted_unit_plans")
public class AdaptedUnitPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @Column(name = "unit_plan_id", nullable = false)
    private Long unitPlanId;

    @NotNull
    @Column(name = "student_profile_id", nullable = false)
    private Long studentProfileId;

    @NotNull
    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @NotNull
    @Size(max = 10)
    @Column(name = "preferred_language", nullable = false, length = 10)
    private String preferredLanguage;

    @Column(name = "adaptation_summary", columnDefinition = "text")
    private String adaptationSummary;

    @Column(name = "adapted_overview", columnDefinition = "text")
    private String adaptedOverview;

    @Column(name = "adapted_activities_json", columnDefinition = "text")
    private String adaptedActivitiesJson;

    @Column(name = "adapted_assessments_json", columnDefinition = "text")
    private String adaptedAssessmentsJson;

    @Column(name = "general_recommendations_json", columnDefinition = "text")
    private String generalRecommendationsJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUnitPlanId() {
        return unitPlanId;
    }

    public void setUnitPlanId(Long unitPlanId) {
        this.unitPlanId = unitPlanId;
    }

    public Long getStudentProfileId() {
        return studentProfileId;
    }

    public void setStudentProfileId(Long studentProfileId) {
        this.studentProfileId = studentProfileId;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getAdaptationSummary() {
        return adaptationSummary;
    }

    public void setAdaptationSummary(String adaptationSummary) {
        this.adaptationSummary = adaptationSummary;
    }

    public String getAdaptedOverview() {
        return adaptedOverview;
    }

    public void setAdaptedOverview(String adaptedOverview) {
        this.adaptedOverview = adaptedOverview;
    }

    public String getAdaptedActivitiesJson() {
        return adaptedActivitiesJson;
    }

    public void setAdaptedActivitiesJson(String adaptedActivitiesJson) {
        this.adaptedActivitiesJson = adaptedActivitiesJson;
    }

    public String getAdaptedAssessmentsJson() {
        return adaptedAssessmentsJson;
    }

    public void setAdaptedAssessmentsJson(String adaptedAssessmentsJson) {
        this.adaptedAssessmentsJson = adaptedAssessmentsJson;
    }

    public String getGeneralRecommendationsJson() {
        return generalRecommendationsJson;
    }

    public void setGeneralRecommendationsJson(String generalRecommendationsJson) {
        this.generalRecommendationsJson = generalRecommendationsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
