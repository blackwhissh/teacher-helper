package com.newton.teacher_helper.adaptation;

import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptInternalUnitRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptInternalUnitResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedUnitPlanResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptPdfRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptFeedbackRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptFeedbackResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackDetailResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackAnalyticsResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.PromptFeedbackPageResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptRequest;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptResponse;
import com.newton.teacher_helper.student.StudentProfile;
import com.newton.teacher_helper.student.StudentProfileRepository;
import com.newton.teacher_helper.unit.UnitPlan;
import com.newton.teacher_helper.unit.UnitPlanRepository;
import com.newton.teacher_helper.user.User;
import com.newton.teacher_helper.user.UserRepository;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/adaptations")
public class AdaptationController {
    private static final Logger log = LoggerFactory.getLogger(AdaptationController.class);

    private final UnitPlanRepository unitPlanRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final UserRepository userRepository;
    private final AdaptationService adaptationService;
    private final AdaptationPdfService adaptationPdfService;
    private final CustomPromptFeedbackService customPromptFeedbackService;

    public AdaptationController(UnitPlanRepository unitPlanRepository,
                                StudentProfileRepository studentProfileRepository,
                                UserRepository userRepository,
                                AdaptationService adaptationService,
                                AdaptationPdfService adaptationPdfService,
                                CustomPromptFeedbackService customPromptFeedbackService) {
        this.unitPlanRepository = unitPlanRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.userRepository = userRepository;
        this.adaptationService = adaptationService;
        this.adaptationPdfService = adaptationPdfService;
        this.customPromptFeedbackService = customPromptFeedbackService;
    }

    @PostMapping("/custom")
    public ResponseEntity<CustomPromptResponse> runCustomPrompt(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody CustomPromptRequest request
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        StudentProfile profile = null;
        if (request.studentProfileId() != null) {
            profile = studentProfileRepository.findById(request.studentProfileId())
                    .filter(p -> p.getTeacherId().equals(currentUser.getId()))
                    .orElse(null);
            if (profile == null) {
                return ResponseEntity.badRequest().build();
            }
        }

        CustomPromptResponse body = adaptationService.runCustomPrompt(
                profile,
                request.preferredLanguage(),
                request.creativityMode(),
                request.material(),
                request.taskPrompt(),
                request.readyMadePromptId(),
                request.analysisModel(),
                request.translationModel(),
                request.materialType()
        );
        customPromptFeedbackService.recordPromptRun(currentUser.getId(), request, body);

        return ResponseEntity.ok(body);
    }

    @PostMapping(value = "/custom/download-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadCustomPromptPdf(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody CustomPromptPdfRequest request
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        StudentProfile profile = null;
        if (request.studentProfileId() != null) {
            profile = studentProfileRepository.findById(request.studentProfileId())
                    .filter(p -> p.getTeacherId().equals(currentUser.getId()))
                    .orElse(null);
            if (profile == null) {
                return ResponseEntity.badRequest().build();
            }
        }

        CustomPromptResponse response = new CustomPromptResponse(
                profile != null ? profile.getId() : null,
                profile != null ? profile.getStudentName() : null,
                request.preferredLanguage(),
                request.taskPrompt(),
                request.generatedContent(),
                null,
                null,
                null,
                null,
                null,
                null
        );

        try {
            byte[] pdf = adaptationPdfService.generateCustomPromptPdf(response);
            String filename = profile != null
                    ? "custom-prompt-" + profile.getId() + ".pdf"
                    : "custom-prompt.pdf";
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(pdf);
        } catch (Exception ex) {
            log.error("Failed to generate custom prompt PDF for profileId={}",
                    profile != null ? profile.getId() : null, ex);
            return ResponseEntity.internalServerError().build();
        }
    }

    @PostMapping("/custom/feedback")
    public ResponseEntity<CustomPromptFeedbackResponse> submitCustomPromptFeedback(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody CustomPromptFeedbackRequest request
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }
        try {
            return ResponseEntity.ok(customPromptFeedbackService.save(currentUser.getId(), request));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(new CustomPromptFeedbackResponse(null, false, ex.getMessage()));
        }
    }

    @GetMapping("/custom/feedback/analytics")
    public ResponseEntity<PromptFeedbackAnalyticsResponse> getCustomPromptFeedbackAnalytics(
            @AuthenticationPrincipal UserDetails principal
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(customPromptFeedbackService.getAnalytics());
    }

    @GetMapping("/custom/feedback")
    public ResponseEntity<PromptFeedbackPageResponse> getCustomPromptFeedback(
            @AuthenticationPrincipal UserDetails principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(customPromptFeedbackService.getFeedbackPage(currentUser.getId(), page, size));
    }

    @GetMapping("/custom/feedback/{feedbackId}")
    public ResponseEntity<PromptFeedbackDetailResponse> getCustomPromptFeedbackDetail(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable String feedbackId
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }
        try {
            return ResponseEntity.ok(customPromptFeedbackService.getFeedbackDetail(currentUser.getId(), feedbackId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/internal")
    public ResponseEntity<AdaptInternalUnitResponse> adaptInternalUnit(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody AdaptInternalUnitRequest request
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        UnitPlan unit = unitPlanRepository.findById(request.unitPlanId())
                .filter(u -> u.getTeacherId().equals(currentUser.getId()))
                .orElse(null);
        if (unit == null) {
            return ResponseEntity.notFound().build();
        }

        List<StudentProfile> profiles = studentProfileRepository.findAllById(request.studentProfileIds())
                .stream()
                .filter(p -> p.getTeacherId().equals(currentUser.getId()))
                .toList();

        if (profiles.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }

        List<AdaptedUnitPlanResponse> adaptations = profiles.stream()
                .map(profile -> adaptationService.adaptForStudent(
                        currentUser,
                        unit,
                        profile,
                        request.preferredLanguage(),
                        request.analysisModel(),
                        request.translationModel()
                ))
                .toList();

        AdaptInternalUnitResponse body = new AdaptInternalUnitResponse(
                unit.getId(),
                unit.getTitle(),
                adaptations
        );

        return ResponseEntity.ok(body);
    }

    @GetMapping("/unit/{unitPlanId}")
    public ResponseEntity<List<AdaptedUnitPlanResponse>> getAdaptationsByUnit(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long unitPlanId
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        UnitPlan unit = unitPlanRepository.findById(unitPlanId)
                .filter(u -> u.getTeacherId().equals(currentUser.getId()))
                .orElse(null);
        if (unit == null) {
            return ResponseEntity.notFound().build();
        }

        List<AdaptedUnitPlanResponse> body = adaptationService.getAdaptationsForUnit(currentUser, unitPlanId);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdaptedUnitPlanResponse> getAdaptation(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long id
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        return adaptationService.getAdaptation(currentUser, id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteAdaptation(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long id
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        boolean deleted = adaptationService.deleteAdaptation(currentUser, id);
        if (!deleted) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/{id}/download-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadAdaptationPdf(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long id
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        return adaptationService.getAdaptation(currentUser, id)
                .map(adaptation -> {
                    try {
                        byte[] pdf = adaptationPdfService.generatePdf(adaptation);
                        String filename = "adaptation-" + adaptation.unitPlanId() + "-" + adaptation.studentProfileId() + ".pdf";
                        return ResponseEntity.ok()
                                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                                .contentType(MediaType.APPLICATION_PDF)
                                .body(pdf);
                    } catch (Exception ex) {
                        return ResponseEntity.internalServerError().<byte[]>build();
                    }
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private User getCurrentUser(UserDetails principal) {
        if (principal == null) {
            return null;
        }
        return userRepository.findByEmail(principal.getUsername()).orElse(null);
    }
}

