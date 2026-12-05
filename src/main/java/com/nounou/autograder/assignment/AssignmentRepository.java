package com.nounou.autograder.assignment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AssignmentRepository extends JpaRepository<Assignment, Long> {

    @Query("SELECT a FROM Assignment a JOIN FETCH a.course c JOIN FETCH c.teacher WHERE a.id = :id")
    Optional<Assignment> findByIdWithCourseAndTeacher(Long id);

    @Query("SELECT a FROM Assignment a WHERE a.course.id = :courseId ORDER BY a.createdAt DESC")
    List<Assignment> findByCourseIdOrderByCreatedAtDesc(Long courseId);
}
