package com.newton.teacher_helper.adaptation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AdaptedUnitPlanRepository extends JpaRepository<AdaptedUnitPlan, Long> {

    List<AdaptedUnitPlan> findByUnitPlanIdAndTeacherId(Long unitPlanId, Long teacherId);

    List<AdaptedUnitPlan> findByStudentProfileIdAndTeacherId(Long studentProfileId, Long teacherId);

    Optional<AdaptedUnitPlan> findByUnitPlanIdAndStudentProfileIdAndPreferredLanguageAndTeacherId(
            Long unitPlanId, Long studentProfileId, String preferredLanguage, Long teacherId);
}
