package com.newton.teacher_helper.student;

import com.newton.teacher_helper.user.User;
import com.newton.teacher_helper.user.UserRepository;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/student-profiles")
public class StudentProfileController {

    private final StudentProfileRepository studentProfileRepository;
    private final UserRepository userRepository;

    public StudentProfileController(StudentProfileRepository studentProfileRepository,
                                    UserRepository userRepository) {
        this.studentProfileRepository = studentProfileRepository;
        this.userRepository = userRepository;
    }

    @PostMapping
    public ResponseEntity<StudentProfileDtos.StudentProfileResponse> createProfile(
            @AuthenticationPrincipal UserDetails principal,
            @Valid @RequestBody StudentProfileDtos.StudentProfileCreateRequest request
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        StudentProfile profile = new StudentProfile();
        profile.setTeacherId(currentUser.getId());
        profile.setSchoolId(currentUser.getSchoolId());
        applyRequestToEntity(request, profile);

        StudentProfile saved = studentProfileRepository.save(profile);
        StudentProfileDtos.StudentProfileResponse body = mapToResponse(saved);

        return ResponseEntity
                .created(URI.create("/api/student-profiles/" + saved.getId()))
                .body(body);
    }

    @GetMapping
    public ResponseEntity<List<StudentProfileDtos.StudentProfileResponse>> listProfiles(
            @AuthenticationPrincipal UserDetails principal
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        List<StudentProfileDtos.StudentProfileResponse> profiles = studentProfileRepository
                .findByTeacherId(currentUser.getId())
                .stream()
                .map(this::mapToResponse)
                .toList();

        return ResponseEntity.ok(profiles);
    }

    @GetMapping("/{id}")
    public ResponseEntity<StudentProfileDtos.StudentProfileResponse> getProfile(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long id
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        return studentProfileRepository.findById(id)
                .filter(profile -> profile.getTeacherId().equals(currentUser.getId()))
                .map(profile -> ResponseEntity.ok(mapToResponse(profile)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<StudentProfileDtos.StudentProfileResponse> updateProfile(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long id,
            @Valid @RequestBody StudentProfileDtos.StudentProfileUpdateRequest request
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        return studentProfileRepository.findById(id)
                .filter(profile -> profile.getTeacherId().equals(currentUser.getId()))
                .map(existing -> {
                    applyRequestToEntity(request, existing);
                    StudentProfile saved = studentProfileRepository.save(existing);
                    return ResponseEntity.ok(mapToResponse(saved));
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteProfile(
            @AuthenticationPrincipal UserDetails principal,
            @PathVariable Long id
    ) {
        User currentUser = getCurrentUser(principal);
        if (currentUser == null) {
            return ResponseEntity.status(401).build();
        }

        ResponseEntity<?> response = studentProfileRepository.findById(id)
                .filter(profile -> profile.getTeacherId().equals(currentUser.getId()))
                .map(profile -> {
                    studentProfileRepository.delete(profile);
                    return ResponseEntity.noContent().build();
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
        return response;
    }

    private void applyRequestToEntity(StudentProfileDtos.StudentProfileCreateRequest request, StudentProfile profile) {
        profile.setStudentName(request.studentName());
        profile.setProgram(request.program());
        profile.setGradeYear(request.gradeYear());
        profile.setPrimaryCondition(request.primaryCondition());
        profile.setStrengths(request.strengths());
        profile.setInterests(request.interests());
        profile.setLearningStyles(request.learningStyles());
        profile.setAccommodations(request.accommodations());
        profile.setNotesForAi(request.notesForAi());
        profile.setPreferredLanguage(request.preferredLanguage());
    }

    private void applyRequestToEntity(StudentProfileDtos.StudentProfileUpdateRequest request, StudentProfile profile) {
        profile.setStudentName(request.studentName());
        profile.setProgram(request.program());
        profile.setGradeYear(request.gradeYear());
        profile.setPrimaryCondition(request.primaryCondition());
        profile.setStrengths(request.strengths());
        profile.setInterests(request.interests());
        profile.setLearningStyles(request.learningStyles());
        profile.setAccommodations(request.accommodations());
        profile.setNotesForAi(request.notesForAi());
        profile.setPreferredLanguage(request.preferredLanguage());
    }

    private StudentProfileDtos.StudentProfileResponse mapToResponse(StudentProfile profile) {
        return new StudentProfileDtos.StudentProfileResponse(
                profile.getId(),
                profile.getStudentName(),
                profile.getProgram(),
                profile.getGradeYear(),
                profile.getPrimaryCondition(),
                profile.getStrengths(),
                profile.getInterests(),
                profile.getLearningStyles(),
                profile.getAccommodations(),
                profile.getNotesForAi(),
                profile.getPreferredLanguage(),
                profile.getTeacherId(),
                profile.getSchoolId(),
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }

    private User getCurrentUser(UserDetails principal) {
        if (principal == null) {
            return null;
        }
        return userRepository.findByEmail(principal.getUsername()).orElse(null);
    }
}

