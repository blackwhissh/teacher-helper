package com.newton.teacher_helper.student;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StudentProfileRepository extends JpaRepository<StudentProfile, Long> {

    List<StudentProfile> findByTeacherId(Long teacherId);
}

