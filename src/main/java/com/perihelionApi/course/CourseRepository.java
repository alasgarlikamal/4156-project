/*
    AI usage: Course and Enrollment CRUD: Grok 4.7, ~111K tokens
    AI usage: Static analysis fixes: Fable 5.2, token count unavailable
 */
package com.perihelionApi.course;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for {@link Course} entities.
 */
public interface CourseRepository extends JpaRepository<Course, Long> {

    /**
     * Returns every course ordered by title.
     *
     * @return all courses
     */
    List<Course> findAllByOrderByTitleAsc();

    /**
     * Returns courses with the given code.
     *
     * @param code an exact course code
     * @return the matching courses ordered by title
     */
    List<Course> findByCodeOrderByTitleAsc(String code);

}
