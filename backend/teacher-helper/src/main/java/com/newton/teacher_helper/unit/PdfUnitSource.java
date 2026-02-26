package com.newton.teacher_helper.unit;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "pdf_unit_sources")
public class PdfUnitSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Where the PDF file is stored (local disk path or remote URL).
     */
    @Column(name = "file_path", nullable = false, length = 1024)
    private String filePath;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    /**
     * Language hint for the source content (e.g. "EN", "KA").
     */
    @Column(name = "language", length = 10)
    private String language;

    /**
     * JSON blob with detected structure (overview/objectives/activities/assessments, etc.).
     */
    @Column(name = "detected_structure_json", columnDefinition = "text")
    private String detectedStructureJson;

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

    public PdfUnitSource() {
    }

    public Long getId() {
        return id;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public void setOriginalFilename(String originalFilename) {
        this.originalFilename = originalFilename;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getDetectedStructureJson() {
        return detectedStructureJson;
    }

    public void setDetectedStructureJson(String detectedStructureJson) {
        this.detectedStructureJson = detectedStructureJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

