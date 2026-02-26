package com.newton.teacher_helper.unit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UnitPlanRepository extends JpaRepository<UnitPlan, Long> {

    List<UnitPlan> findByTeacherId(Long teacherId);
}

