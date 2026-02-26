package com.newton.teacher_helper.student;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@Entity
@Table(name = "student_profiles")
public class StudentProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Owner information – used to scope access for teachers.
     */
    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "school_id", length = 100)
    private String schoolId;

    @NotBlank
    @Size(max = 255)
    @Column(name = "student_name", nullable = false, length = 255)
    private String studentName;

    /**
     * E.g. IB, national curriculum, etc.
     */
    @NotBlank
    @Size(max = 100)
    @Column(name = "program", nullable = false, length = 100)
    private String program;

    /**
     * Grade/year as a simple label (e.g. "Grade 5").
     */
    @NotBlank
    @Size(max = 50)
    @Column(name = "grade_year", nullable = false, length = 50)
    private String gradeYear;

    /**
     * Primary condition/diagnosis label; additional detail can go into notes.
     */
    @NotBlank
    @Size(max = 255)
    @Column(name = "primary_condition", nullable = false, length = 255)
    private String primaryCondition;

    @Column(name = "strengths", columnDefinition = "text")
    private String strengths;

    @Column(name = "interests", columnDefinition = "text")
    private String interests;

    @Column(name = "learning_styles", columnDefinition = "text")
    private String learningStyles;

    @Column(name = "accommodations", columnDefinition = "text")
    private String accommodations;

    @Column(name = "notes_for_ai", columnDefinition = "text")
    private String notesForAi;

    /**
     * Preferred language for AI output and documentation (e.g. "EN", "KA").
     */
    @NotNull
    @Size(max = 10)
    @Column(name = "preferred_language", nullable = false, length = 10)
    private String preferredLanguage;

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

    public StudentProfile() {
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

    public String getStudentName() {
        return studentName;
    }

    public void setStudentName(String studentName) {
        this.studentName = studentName;
    }

    public String getProgram() {
        return program;
    }

    public void setProgram(String program) {
        this.program = program;
    }

    public String getGradeYear() {
        return gradeYear;
    }

    public void setGradeYear(String gradeYear) {
        this.gradeYear = gradeYear;
    }

    public String getPrimaryCondition() {
        return primaryCondition;
    }

    public void setPrimaryCondition(String primaryCondition) {
        this.primaryCondition = primaryCondition;
    }

    public String getStrengths() {
        return strengths;
    }

    public void setStrengths(String strengths) {
        this.strengths = strengths;
    }

    public String getInterests() {
        return interests;
    }

    public void setInterests(String interests) {
        this.interests = interests;
    }

    public String getLearningStyles() {
        return learningStyles;
    }

    public void setLearningStyles(String learningStyles) {
        this.learningStyles = learningStyles;
    }

    public String getAccommodations() {
        return accommodations;
    }

    public void setAccommodations(String accommodations) {
        this.accommodations = accommodations;
    }

    public String getNotesForAi() {
        return notesForAi;
    }

    public void setNotesForAi(String notesForAi) {
        this.notesForAi = notesForAi;
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

