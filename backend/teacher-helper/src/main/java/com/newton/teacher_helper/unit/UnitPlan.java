package com.newton.teacher_helper.unit;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Entity
@Table(name = "unit_plans")
public class UnitPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Owner information – used to scope access for teachers, mirroring StudentProfile.
     */
    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "school_id", length = 100)
    private String schoolId;

    @NotBlank
    @Size(max = 255)
    @Column(name = "title", nullable = false, length = 255)
    private String title;

    /**
     * Program / curriculum label (e.g. IB, national curriculum).
     */
    @NotBlank
    @Size(max = 100)
    @Column(name = "program", nullable = false, length = 100)
    private String program;

    @NotBlank
    @Size(max = 150)
    @Column(name = "subject", nullable = false, length = 150)
    private String subject;

    @NotBlank
    @Size(max = 50)
    @Column(name = "grade_year", nullable = false, length = 50)
    private String gradeYear;

    /**
     * Optional type of plan: e.g. "UNIT" (default) or "ASSIGNMENT".
     * Used to distinguish full unit plans from standalone assignments that
     * still reuse the same storage and adaptation pipeline.
     */
    @Column(name = "plan_type", length = 30)
    private String planType;

    /**
     * Duration (e.g. "6 weeks", "4 weeks").
     */
    @Size(max = 50)
    @Column(name = "duration", length = 50)
    private String duration;

    /**
     * Structured content: sections, headings, and content hierarchy.
     * Single source of truth for all editable unit plan content.
     */
    @Column(name = "structured_content_json", columnDefinition = "text")
    private String structuredContentJson;

    /**
     * Optional link to a PDF source that this unit was derived from.
     */
    @OneToOne
    @JoinColumn(name = "pdf_source_id")
    private PdfUnitSource pdfSource;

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

    public UnitPlan() {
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

    public String getSchoolId() {
        return schoolId;
    }

    public void setSchoolId(String schoolId) {
        this.schoolId = schoolId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getProgram() {
        return program;
    }

    public void setProgram(String program) {
        this.program = program;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getGradeYear() {
        return gradeYear;
    }

    public void setGradeYear(String gradeYear) {
        this.gradeYear = gradeYear;
    }

    public String getDuration() {
        return duration;
    }

    public void setDuration(String duration) {
        this.duration = duration;
    }

    public String getPlanType() {
        return planType;
    }

    public void setPlanType(String planType) {
        this.planType = planType;
    }

    public String getStructuredContentJson() {
        return structuredContentJson;
    }

    public void setStructuredContentJson(String structuredContentJson) {
        this.structuredContentJson = structuredContentJson;
    }

    public PdfUnitSource getPdfSource() {
        return pdfSource;
    }

    public void setPdfSource(PdfUnitSource pdfSource) {
        this.pdfSource = pdfSource;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
