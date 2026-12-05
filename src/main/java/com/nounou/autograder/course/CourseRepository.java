package com.nounou.autograder.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface CourseRepository extends JpaRepository<Course, Long> {

    boolean existsByJoinCode(String joinCode);

    Optional<Course> findByJoinCode(String joinCode);

    @Query("SELECT c FROM Course c JOIN FETCH c.teacher WHERE c.id = :id")
    Optional<Course> findByIdWithTeacher(Long id);

    @Query("SELECT c FROM Course c JOIN FETCH c.teacher WHERE c.teacher.id = :teacherId ORDER BY c.createdAt DESC")
    List<Course> findByTeacherIdWithTeacher(Long teacherId);

    @Query("SELECT e.course FROM Enrollment e JOIN FETCH e.course.teacher WHERE e.student.id = :studentId ORDER BY e.enrolledAt DESC")
    List<Course> findEnrolledCoursesByStudentId(Long studentId);

    @Query("SELECT c FROM Course c JOIN FETCH c.teacher ORDER BY c.createdAt DESC")
    List<Course> findAllWithTeacher();
}
