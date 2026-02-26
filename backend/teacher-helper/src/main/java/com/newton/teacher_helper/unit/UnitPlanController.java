package com.newton.teacher_helper.unit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.newton.teacher_helper.user.User;
import com.newton.teacher_helper.user.UserRepository;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/unit-plans")
public class UnitPlanController {

    private final UnitPlanRepository unitPlanRepository;
    private final PdfUnitSourceRepository pdfUnitSourceRepository;
    private final PdfUnitParsingService parsingService;
    private final AssignmentPdfParsingService assignmentParsingService;
    private final UserRepository userRepository;

    @Value("${unit-plan.pdf.upload-dir:uploads}")
    private String uploadDir;

    public UnitPlanController(UnitPlanRepository unitPlanRepository,
                              PdfUnitSourceRepository pdfUnitSourceRepository,
                              PdfUnitParsingService parsingService,
                              AssignmentPdfParsingService assignmentParsingService,
                              UserRepository userRepository) {
        this.unitPlanRepository = unitPlanRepository;
        this.pdfUnitSourceRepository = pdfUnitSourceRepository;
        this.parsingService = parsingService;
        this.assignmentParsingService = assignmentParsingService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public ResponseEntity<List<UnitPlanDtos.UnitPlanResponse>> list(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(value = "type", required = false) String type
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        List<UnitPlan> plans = unitPlanRepository.findByTeacherId(user.getId());
        String normalizedType = type != null ? type.trim().toUpperCase() : "UNIT";
        List<UnitPlan> filtered = plans.stream()
                .filter(p -> {
                    String planType = p.getPlanType();
                    if ("ASSIGNMENT".equals(normalizedType)) {
                        return "ASSIGNMENT".equalsIgnoreCase(planType);
                    }
                    // Default: treat null as UNIT for backwards compatibility
                    return planType == null || "UNIT".equalsIgnoreCase(planType);
                })
                .toList();

        List<UnitPlanDtos.UnitPlanResponse> dtos = filtered.stream()
                .map(this::toResponse)
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/{id}")
    public ResponseEntity<UnitPlanDtos.UnitPlanResponse> get(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return unitPlanRepository.findById(id)
                .filter(u -> u.getTeacherId().equals(user.getId()))
                .map(this::toResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<UnitPlanDtos.UnitPlanResponse> create(
            @Valid @RequestBody UnitPlanDtos.UnitPlanCreateRequest request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        UnitPlan plan = new UnitPlan();
        plan.setTeacherId(user.getId());
        plan.setTitle(request.title());
        plan.setProgram(request.program());
        plan.setSubject(request.subject());
        plan.setGradeYear(request.gradeYear());
        plan.setDuration(request.duration());
        plan.setPlanType("UNIT");
        if (request.structuredContent() != null) {
            try {
                plan.setStructuredContentJson(parsingService.toJson(request.structuredContent()));
            } catch (JsonProcessingException e) {
                return ResponseEntity.badRequest().build();
            }
        }

        plan = unitPlanRepository.save(plan);
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(plan));
    }

    @PutMapping("/{id}")
    public ResponseEntity<UnitPlanDtos.UnitPlanResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody UnitPlanDtos.UnitPlanUpdateRequest request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        UnitPlan plan = unitPlanRepository.findById(id)
                .filter(u -> u.getTeacherId().equals(user.getId()))
                .orElse(null);
        if (plan == null) {
            return ResponseEntity.notFound().build();
        }
        if (request.title() != null) plan.setTitle(request.title());
        if (request.program() != null) plan.setProgram(request.program());
        if (request.subject() != null) plan.setSubject(request.subject());
        if (request.gradeYear() != null) plan.setGradeYear(request.gradeYear());
        if (request.duration() != null) plan.setDuration(request.duration());
        if (request.structuredContent() != null) {
            try {
                plan.setStructuredContentJson(parsingService.toJson(request.structuredContent()));
            } catch (JsonProcessingException e) {
                return ResponseEntity.badRequest().build();
            }
        }
        plan = unitPlanRepository.save(plan);
        return ResponseEntity.ok(toResponse(plan));
    }

    @PostMapping(value = "/upload-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UnitPlanDtos.UnitPlanUploadResponse> uploadPdf(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "No file provided"));
        }

        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".pdf")) {
            return ResponseEntity.badRequest()
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "PDF file required"));
        }

        try {
            Path uploadPath = Paths.get(uploadDir).toAbsolutePath();
            Files.createDirectories(uploadPath);
            String storedName = UUID.randomUUID() + "_" + filename;
            Path dest = uploadPath.resolve(storedName);
            file.transferTo(dest.toFile());

            PdfUnitSource pdfSource = new PdfUnitSource();
            pdfSource.setFilePath(dest.toAbsolutePath().toString());
            pdfSource.setOriginalFilename(filename);
            pdfSource = pdfUnitSourceRepository.save(pdfSource);

            UnitPlanStructuredContent content;
            try (InputStream is = Files.newInputStream(dest)) {
                content = parsingService.parsePdf(is);
            }

            SummaryMetadata meta = extractSummaryMetadata(content);
            UnitPlanStructuredContent contentWithoutSummary = removeSummarySection(content);

            pdfSource.setDetectedStructureJson(parsingService.toJson(contentWithoutSummary));
            pdfUnitSourceRepository.save(pdfSource);

            UnitPlan plan = new UnitPlan();
            plan.setTeacherId(user.getId());
            plan.setTitle(content.title());
            plan.setProgram(meta.program());
            plan.setSubject(meta.subject());
            plan.setGradeYear(meta.gradeYear());
            plan.setDuration(meta.duration());
            plan.setStructuredContentJson(parsingService.toJson(contentWithoutSummary));
            plan.setPdfSource(pdfSource);
            plan.setPlanType("UNIT");
            plan = unitPlanRepository.save(plan);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(
                            plan.getId(),
                            plan.getTitle(),
                            "PDF parsed successfully"
                    ));
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "Upload failed: " + msg));
        }
    }

    /**
     * Upload and parse a standalone assignment PDF.
     * Creates a lightweight {@link UnitPlan} with type "ASSIGNMENT" so the
     * existing adaptation flow can be reused.
     */
    @PostMapping(value = "/upload-assignment-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UnitPlanDtos.UnitPlanUploadResponse> uploadAssignmentPdf(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "No file provided"));
        }

        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".pdf")) {
            return ResponseEntity.badRequest()
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "PDF file required"));
        }

        try {
            Path uploadPath = Paths.get(uploadDir).toAbsolutePath();
            Files.createDirectories(uploadPath);
            String storedName = UUID.randomUUID() + "_" + filename;
            Path dest = uploadPath.resolve(storedName);
            file.transferTo(dest.toFile());

            PdfUnitSource pdfSource = new PdfUnitSource();
            pdfSource.setFilePath(dest.toAbsolutePath().toString());
            pdfSource.setOriginalFilename(filename);
            pdfSource = pdfUnitSourceRepository.save(pdfSource);

            AssignmentPdfParsingService.AssignmentPdfParsingResult parsingResult;
            try (InputStream is = Files.newInputStream(dest)) {
                parsingResult = assignmentParsingService.parse(is);
            }

            UnitPlanStructuredContent content = parsingResult.structuredContent();

            pdfSource.setDetectedStructureJson(parsingService.toJson(content));
            pdfUnitSourceRepository.save(pdfSource);

            UnitPlan plan = new UnitPlan();
            plan.setTeacherId(user.getId());
            plan.setTitle(content.title());
            plan.setProgram(parsingResult.program() != null ? parsingResult.program() : "IB MYP");
            plan.setSubject(parsingResult.subject() != null ? parsingResult.subject() : "Assignment");
            plan.setGradeYear(parsingResult.gradeYear() != null ? parsingResult.gradeYear() : "Year 5");
            plan.setDuration(null);
            plan.setStructuredContentJson(parsingService.toJson(content));
            plan.setPdfSource(pdfSource);
            plan.setPlanType("ASSIGNMENT");
            plan = unitPlanRepository.save(plan);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(
                            plan.getId(),
                            plan.getTitle(),
                            "Assignment PDF parsed successfully"
                    ));
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "Upload failed: " + msg));
        }
    }

    /**
     * Create an assignment from pasted raw text (no PDF).
     * Same adaptation flow as PDF-based assignments.
     */
    @PostMapping("/create-assignment-from-text")
    public ResponseEntity<UnitPlanDtos.UnitPlanUploadResponse> createAssignmentFromText(
            @Valid @RequestBody UnitPlanDtos.CreateAssignmentFromTextRequest request,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String content = request.content() != null ? request.content().trim() : "";
        if (content.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "Assignment content is required"));
        }

        String title = request.title() != null ? request.title().trim() : "";
        if (title.isEmpty()) {
            String firstLine = content.lines().findFirst().orElse("").trim();
            title = firstLine.length() > 255 ? firstLine.substring(0, 255) : (firstLine.isEmpty() ? "Assignment" : firstLine);
        } else if (title.length() > 255) {
            title = title.substring(0, 255);
        }

        UnitPlanStructuredContent.Section assignmentSection = new UnitPlanStructuredContent.Section(
                "assignment",
                "Assignment",
                content,
                null
        );
        UnitPlanStructuredContent structuredContent = new UnitPlanStructuredContent(
                title,
                List.of(assignmentSection),
                "IB MYP"
        );

        try {
            UnitPlan plan = new UnitPlan();
            plan.setTeacherId(user.getId());
            plan.setTitle(title);
            plan.setProgram("IB MYP");
            plan.setSubject("Assignment");
            plan.setGradeYear("Year 5");
            plan.setDuration(null);
            plan.setStructuredContentJson(parsingService.toJson(structuredContent));
            plan.setPdfSource(null);
            plan.setPlanType("ASSIGNMENT");
            plan = unitPlanRepository.save(plan);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(
                            plan.getId(),
                            plan.getTitle(),
                            "Assignment created from text"
                    ));
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new UnitPlanDtos.UnitPlanUploadResponse(null, null, "Failed to create assignment: " + msg));
        }
    }

    @DeleteMapping("/{id}")
    @SuppressWarnings("unchecked")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails principal
    ) {
        User user = getCurrentUser(principal);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        ResponseEntity<?> result = unitPlanRepository.findById(id)
                .filter(plan -> plan.getTeacherId().equals(user.getId()))
                .map(plan -> {
                    PdfUnitSource pdfSource = plan.getPdfSource();
                    String filePath = pdfSource != null ? pdfSource.getFilePath() : null;

                    unitPlanRepository.delete(plan);

                    if (pdfSource != null) {
                        pdfUnitSourceRepository.delete(pdfSource);
                        if (filePath != null && !filePath.isBlank()) {
                            try {
                                Files.deleteIfExists(Path.of(filePath));
                            } catch (IOException ignored) {
                            }
                        }
                    }
                    return ResponseEntity.noContent().build();
                })
                .orElse(ResponseEntity.notFound().build());
        return (ResponseEntity<Void>) result;
    }

    private UnitPlanDtos.UnitPlanResponse toResponse(UnitPlan plan) {
        UnitPlanStructuredContent content = null;
        if (plan.getStructuredContentJson() != null && !plan.getStructuredContentJson().isBlank()) {
            try {
                content = UnitPlanPdfParser.applyKeyConceptsTransform(
                        parsingService.fromJson(plan.getStructuredContentJson()));
            } catch (JsonProcessingException ignored) {
            }
        }
        Long pdfSourceId = plan.getPdfSource() != null ? plan.getPdfSource().getId() : null;
        return new UnitPlanDtos.UnitPlanResponse(
                plan.getId(),
                plan.getTitle(),
                plan.getProgram(),
                plan.getSubject(),
                plan.getGradeYear(),
                plan.getDuration(),
                content,
                pdfSourceId,
                plan.getCreatedAt(),
                plan.getUpdatedAt()
        );
    }

    private User getCurrentUser(UserDetails principal) {
        if (principal == null) return null;
        return userRepository.findByEmail(principal.getUsername()).orElse(null);
    }

    private record SummaryMetadata(String program, String subject, String gradeYear, String duration) {}

    /**
     * Extract subject, gradeYear, and duration from the Summary section.
     * Program is extracted from footer (e.g. "IB MYP Python Software Design") by the parser.
     */
    private static SummaryMetadata extractSummaryMetadata(UnitPlanStructuredContent content) {
        StringBuilder summaryText = new StringBuilder();
        if (content.sections() != null) {
            for (var s : content.sections()) {
                if ("summary".equalsIgnoreCase(s.id())) {
                    appendSectionText(s, summaryText);
                    break;
                }
            }
        }
        String summary = summaryText.toString();

        String subject = extractSubject(summary);
        String gradeYear = extractGradeYear(summary);
        String duration = extractDuration(summary);
        String program = content.program();

        return new SummaryMetadata(program, subject, gradeYear, duration);
    }

    private static void appendSectionText(UnitPlanStructuredContent.Section s, StringBuilder sb) {
        if (s.content() != null) sb.append(s.content()).append("\n");
        if (s.headings() != null) {
            for (var h : s.headings()) {
                if (h.content() != null) sb.append(h.content()).append("\n");
            }
        }
    }

    private static String extractSubject(String summary) {
        // Values line: "Digital Design Year 4, Year 5 Week 3, January 6 weeks" -> subject is before "Year"
        Matcher yearMatch = Pattern.compile("\\bYear\\s+\\d+", Pattern.CASE_INSENSITIVE).matcher(summary);
        if (!yearMatch.find()) return null;
        String beforeYear = summary.substring(0, yearMatch.start());
        String valuesLine = beforeYear.contains("\n") ? beforeYear.substring(beforeYear.lastIndexOf('\n') + 1) : beforeYear;
        return valuesLine.trim().isEmpty() ? null : valuesLine.trim();
    }

    private static String extractGradeYear(String summary) {
        // Match "Year 4, Year 5" or "Year 5"
        Matcher m = Pattern.compile("(Year\\s+\\d+(?:\\s*,\\s*Year\\s+\\d+)*)", Pattern.CASE_INSENSITIVE).matcher(summary);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String extractDuration(String summary) {
        Matcher m = Pattern.compile("(\\d+)\\s*(weeks?|days?|months?)", Pattern.CASE_INSENSITIVE).matcher(summary);
        return m.find() ? m.group(1) + " " + m.group(2) : null;
    }

    /**
     * Remove Summary section from content so it is not displayed.
     */
    private static UnitPlanStructuredContent removeSummarySection(UnitPlanStructuredContent content) {
        if (content.sections() == null) return content;
        List<UnitPlanStructuredContent.Section> filtered = new ArrayList<>();
        for (var s : content.sections()) {
            if (!"summary".equalsIgnoreCase(s.id())) {
                filtered.add(s);
            }
        }
        return new UnitPlanStructuredContent(content.title(), filtered, content.program());
    }
}
