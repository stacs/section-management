package edu.virginia.its.canvas.section.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import edu.virginia.its.canvas.section.SectionManagementApplication;
import edu.virginia.its.canvas.section.SecurityConfig;
import edu.virginia.its.canvas.section.api.CanvasApi;
import edu.virginia.its.canvas.section.model.BoomiResponses.SisSection;
import edu.virginia.its.canvas.section.model.CanvasResponses.CanvasSection;
import edu.virginia.its.canvas.section.model.CanvasResponses.Course;
import edu.virginia.its.canvas.section.model.CanvasResponses.Enrollment;
import edu.virginia.its.canvas.section.model.CanvasResponses.Term;
import edu.virginia.its.canvas.section.model.SectionDTO;
import edu.virginia.its.canvas.section.model.TermDTO;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@SpringBootTest
@ContextConfiguration(classes = {SectionManagementApplication.class, SecurityConfig.class})
class SectionManagementServiceTest {
  @MockitoBean private CanvasApi canvasApi;
  @MockitoBean private WaitlistedSectionService waitlistedSectionService;

  @Autowired private SectionManagementService sectionManagementService;

  @Test
  void testGetUsersTeachingSections() {
    Term fall24 = new Term("1", "Fall 2024", "1248");
    Term wiseFall24 = new Term("2", "Wise Fall 2024", "2425FA");
    Term adminTerm = new Term("3", "Training/Admin Term", "9999");
    Term noSisTerm = new Term("4", "Default Term", null);
    // The user's own token doesn't get term SIS IDs, so they come from the service account's
    // term lookup
    when(canvasApi.getTerms()).thenReturn(List.of(fall24, wiseFall24, adminTerm, noSisTerm));
    Course course1 = new Course("1", "Course 1", "C1", "sis-course-1", withoutSisId(fall24));
    Course course2 = new Course("2", "Course 2", "C2", "sis-course-2", withoutSisId(wiseFall24));
    Course course3 = new Course("3", "Course 3", "C3", "sis-course-3", withoutSisId(adminTerm));
    Course course4 = new Course("4", "Course 4", "C4", "sis-course-4", noSisTerm);
    // Teacher and TA courses are fetched separately so the same course can come back twice
    when(canvasApi.getUsersTeachingCourses("user"))
        .thenReturn(List.of(course1, course2, course1, course3, course4));

    CanvasSection section1 =
        new CanvasSection(
            "1", "1", "Section 1", "1248_PHYS_1050-001_CGAS", "sis-course-1", null, 25);
    CanvasSection section2 =
        new CanvasSection("2", "1", "Section 2", null, "sis-course-1", null, 10);
    CanvasSection section3 =
        new CanvasSection("3", "2", "Section 3", "custom-section", "sis-course-2", "1", 5);
    when(canvasApi.getCourseSections("1")).thenReturn(List.of(section1, section2));
    when(canvasApi.getCourseSections("2")).thenReturn(List.of(section3));

    SisSection sisSection = new SisSection("1248", "PHYS", "1050", "001", "CGAS", true, 3);
    when(waitlistedSectionService.getWaitlistStatusForSections(any()))
        .thenReturn(new ArrayList<>(List.of(sisSection)));

    List<SectionDTO> result = sectionManagementService.getUsersTeachingSections("user");

    // Duplicate courses are only looked up once and courses with invalid terms are skipped
    verify(canvasApi, times(1)).getCourseSections("1");
    verify(canvasApi, times(1)).getCourseSections("2");
    verify(canvasApi, never()).getCourseSections("3");
    verify(canvasApi, never()).getCourseSections("4");
    // Sections without a SIS ID are left out, the rest are sorted by SIS ID
    assertEquals(2, result.size());
    SectionDTO result1 = result.get(0);
    assertEquals("1", result1.getId());
    assertEquals("1248_PHYS_1050-001_CGAS", result1.getSisId());
    assertEquals(new TermDTO("1248", "Fall 2024"), result1.getTerm());
    assertEquals(25, result1.getTotalStudents());
    assertFalse(result1.isCrosslisted());
    assertTrue(result1.isWaitlistDataFound());
    assertTrue(result1.isWaitlist());
    assertEquals(3, result1.getWaitlistStudents());
    // This section's SIS ID doesn't start with a term so the course's term is used
    SectionDTO result2 = result.get(1);
    assertEquals("3", result2.getId());
    assertEquals(new TermDTO("2425FA", "Wise Fall 2024"), result2.getTerm());
    assertTrue(result2.isCrosslisted());
    assertEquals("1", result2.getCrosslistedCourseId());
    assertFalse(result2.isWaitlistDataFound());
    assertFalse(result2.isWaitlist());
    assertEquals(0, result2.getWaitlistStudents());
  }

  @Test
  void testGetUserCourses_termNotFound() {
    Term unknownTerm = new Term("5", "Unknown Term", null);
    Course course = new Course("1", "Course 1", "C1", "sis-course-1", unknownTerm);
    when(canvasApi.getUsersTeachingCourses("user")).thenReturn(List.of(course));
    when(canvasApi.getTerms()).thenReturn(List.of(new Term("1", "Fall 2024", "1248")));

    // A course whose term isn't in the lookup keeps the term Canvas gave it
    assertEquals(List.of(course), sectionManagementService.getUserCourses("user"));
  }

  private static Term withoutSisId(Term term) {
    return new Term(term.id(), term.name(), null);
  }

  @Test
  void testCrosslistSection() {
    SectionDTO section = new SectionDTO();
    section.setId("1");
    assertTrue(sectionManagementService.crosslistSection(section, "2"));
    verify(canvasApi).crosslistSection("1", "2");

    when(canvasApi.crosslistSection("1", "2")).thenThrow(new RuntimeException("API error"));
    assertFalse(sectionManagementService.crosslistSection(section, "2"));
  }

  @Test
  void testDeCrosslistSection() {
    SectionDTO section = new SectionDTO();
    section.setId("1");
    assertTrue(sectionManagementService.deCrosslistSection(section));
    verify(canvasApi).deCrosslistSection("1");

    when(canvasApi.deCrosslistSection("1")).thenThrow(new RuntimeException("API error"));
    assertFalse(sectionManagementService.deCrosslistSection(section));
  }

  @Test
  void testRemoveUserFromCourse_unauthorized() {
    Enrollment teacher = getEnrollment("1", "TeacherEnrollment", "user");
    when(canvasApi.getCourseEnrollments("10")).thenReturn(List.of(teacher));
    when(canvasApi.deleteUserEnrollment("10", "1"))
        .thenThrow(WebClientResponseException.create(401, "Unauthorized", null, null, null));

    // Rethrown so spring-security-canvas-api can reauthorize the user
    assertThrows(
        WebClientResponseException.Unauthorized.class,
        () -> sectionManagementService.removeUserFromCourse("user", "10"));
  }

  @Test
  void testRemoveUserFromCourse() {
    Enrollment teacher = getEnrollment("1", "TeacherEnrollment", "user");
    Enrollment ta = getEnrollment("2", "TaEnrollment", "user");
    Enrollment otherTeacher = getEnrollment("3", "TeacherEnrollment", "other-user");
    when(canvasApi.getCourseEnrollments("10")).thenReturn(List.of(teacher, ta, otherTeacher));

    assertTrue(sectionManagementService.removeUserFromCourse("user", "10"));
    // Only the user's Teacher enrollment is removed
    verify(canvasApi).deleteUserEnrollment("10", "1");
    verify(canvasApi, times(1)).deleteUserEnrollment(anyString(), anyString());
  }

  @Test
  void testRemoveUserFromCourse_error() {
    Enrollment teacher = getEnrollment("1", "TeacherEnrollment", "user");
    when(canvasApi.getCourseEnrollments("10")).thenReturn(List.of(teacher));
    when(canvasApi.deleteUserEnrollment("10", "1")).thenThrow(new RuntimeException("API error"));

    assertFalse(sectionManagementService.removeUserFromCourse("user", "10"));
  }

  private Enrollment getEnrollment(String id, String role, String sisUserId) {
    return new Enrollment(
        id, "user-" + id, "10", role, role, "active", "sis-course-10", null, sisUserId);
  }
}
