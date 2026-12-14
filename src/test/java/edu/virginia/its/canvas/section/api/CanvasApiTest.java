package edu.virginia.its.canvas.section.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import edu.virginia.its.canvas.lti.util.Constants;
import edu.virginia.its.canvas.section.SectionManagementApplication;
import edu.virginia.its.canvas.section.SecurityConfig;
import edu.virginia.its.canvas.section.model.CanvasResponses;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.List;
import okhttp3.HttpUrl;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.hateoas.Link;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.util.StreamUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@SpringBootTest
@ContextConfiguration(classes = {SectionManagementApplication.class, SecurityConfig.class})
class CanvasApiTest {

  public MockWebServer mockBackEnd;

  private CanvasApi canvasApi;

  @BeforeEach
  public void init() throws IOException {
    mockBackEnd = new MockWebServer();
    mockBackEnd.start();
    String baseUrl = String.format("http://localhost:%s", mockBackEnd.getPort());
    canvasApi = new CanvasApi(WebClient.create(baseUrl), baseUrl, "crosslist-token", 15);
  }

  @AfterEach
  public void tearDown() throws IOException {
    mockBackEnd.shutdown();
  }

  @Test
  void testGetCourse() throws Exception {
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("canvasCourse.json").getInputStream(), Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    CanvasResponses.Course course = canvasApi.getCourse("1");
    assertEquals("My Awesome Canvas Course", course.name());
    assertEquals("my-sis-course", course.sisCourseId());
    assertNotNull(course.term());
    assertEquals("1", course.term().id());
    assertEquals("Spring 2023", course.term().name());
    assertEquals("1232", course.term().sisTermId());
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("/courses/1?include%5B%5D=term", request.getPath());
  }

  @Test
  void testCrosslistSection_noTotalStudents() throws Exception {
    // Canvas only includes total_students when it's requested
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("canvasSectionCrosslist.json").getInputStream(),
            Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    CanvasResponses.CanvasSection section = canvasApi.crosslistSection("5", "2");
    assertNotNull(section);
    assertEquals("2", section.courseId());
    assertEquals(0, section.totalStudents());
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("/sections/5/crosslist/2", request.getPath());
  }

  @Test
  void testGetCourseSections() throws Exception {
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("canvasSections.json").getInputStream(),
            Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    List<CanvasResponses.CanvasSection> sections = canvasApi.getCourseSections("10");
    assertEquals(2, sections.size());
    CanvasResponses.CanvasSection section1 = sections.get(0);
    assertEquals("1", section1.id());
    assertEquals("1248_PHYS_1050-001_CGAS", section1.sisSectionId());
    assertNull(section1.crosslistedCourseId());
    assertEquals(25, section1.totalStudents());
    CanvasResponses.CanvasSection section2 = sections.get(1);
    assertEquals("20", section2.crosslistedCourseId());
    assertEquals(0, section2.totalStudents());
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals(
        "/courses/10/sections?per_page=100&include%5B%5D=total_students", request.getPath());
  }

  @Test
  void testCrosslistSection_error() {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(404));
    // SectionManagementService relies on this throwing to report the failure to the user
    assertThrows(Exception.class, () -> canvasApi.crosslistSection("5", "2"));
  }

  @Test
  void testCrosslistSection_usesCrosslistToken() throws Exception {
    mockBackEnd.enqueue(
        new MockResponse().setBody("{}").addHeader("Content-Type", "application/json"));
    canvasApi.crosslistSection("5", "2");
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("Bearer crosslist-token", request.getHeader("Authorization"));

    mockBackEnd.enqueue(
        new MockResponse().setBody("{}").addHeader("Content-Type", "application/json"));
    canvasApi.deCrosslistSection("5");
    request = mockBackEnd.takeRequest();
    assertEquals("Bearer crosslist-token", request.getHeader("Authorization"));
  }

  @Test
  void testCrosslistSection_unauthorized() {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(401));
    // A 401 here is about the service account's token, so it mustn't look like the user's token
    // expired to spring-security-canvas-api
    Exception ex = assertThrows(Exception.class, () -> canvasApi.crosslistSection("5", "2"));
    assertFalse(ex instanceof WebClientResponseException);
  }

  @Test
  void testGetTerms_paging() throws Exception {
    String json1 =
        StreamUtils.copyToString(
            new ClassPathResource("canvasTerms1.json").getInputStream(), Charset.defaultCharset());
    String json2 =
        StreamUtils.copyToString(
            new ClassPathResource("canvasTerms2.json").getInputStream(), Charset.defaultCharset());
    HttpUrl linkUrl = mockBackEnd.url("/paging");
    mockBackEnd.enqueue(
        new MockResponse()
            .setBody(json1)
            .addHeader("Content-Type", "application/json")
            .addHeader(Constants.CANVAS_LINK_HEADER, Link.of(linkUrl + "-1", "next").toString()));
    mockBackEnd.enqueue(
        new MockResponse().setBody(json2).addHeader("Content-Type", "application/json"));
    List<CanvasResponses.Term> terms = canvasApi.getTerms();
    assertEquals(
        List.of(
            new CanvasResponses.Term("1", "Spring 2023", "1232"),
            new CanvasResponses.Term("2", "Wise Spring 2023", "2223SP")),
        terms);
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("/accounts/self/terms?per_page=100", request.getPath());
    assertEquals("Bearer crosslist-token", request.getHeader("Authorization"));
    request = mockBackEnd.takeRequest();
    assertEquals("/paging-1", request.getPath());
    assertEquals("Bearer crosslist-token", request.getHeader("Authorization"));
  }

  @Test
  void testGetTerms_unauthorized() {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(401));
    // A 401 here is about the service account's token, so it mustn't look like the user's token
    // expired to spring-security-canvas-api
    Exception ex = assertThrows(Exception.class, () -> canvasApi.getTerms());
    assertFalse(ex instanceof WebClientResponseException);
  }

  @Test
  void testGetCourseSections_unauthorized() {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(401));
    assertThrows(
        WebClientResponseException.Unauthorized.class, () -> canvasApi.getCourseSections("10"));
  }

  @Test
  void testDeCrosslistSection_error() {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(404));
    assertThrows(Exception.class, () -> canvasApi.deCrosslistSection("5"));
  }

  @Test
  void testGetCourseEnrollments() throws Exception {
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("canvasEnrollments.json").getInputStream(),
            Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    List<CanvasResponses.Enrollment> enrollments = canvasApi.getCourseEnrollments("10");
    assertEquals(2, enrollments.size());
    CanvasResponses.Enrollment enrollment = enrollments.get(0);
    assertEquals("1", enrollment.id());
    assertEquals("TeacherEnrollment", enrollment.role());
    assertEquals("user", enrollment.sisUserId());
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("/courses/10/enrollments?per_page=100", request.getPath());
  }

  @Test
  void testDeleteUserEnrollment() throws Exception {
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("canvasEnrollment.json").getInputStream(),
            Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    CanvasResponses.Enrollment enrollment = canvasApi.deleteUserEnrollment("10", "1");
    assertNotNull(enrollment);
    assertEquals("deleted", enrollment.enrollmentState());
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("DELETE", request.getMethod());
    assertEquals("/courses/10/enrollments/1?task=delete", request.getPath());
  }

  @Test
  void testDeleteUserEnrollment_error() {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(500));
    assertThrows(Exception.class, () -> canvasApi.deleteUserEnrollment("10", "1"));
  }

  @Test
  void testGetUsersTeachingCourses_paging() throws Exception {
    String json1 =
        StreamUtils.copyToString(
            new ClassPathResource("canvasCourse1.json").getInputStream(), Charset.defaultCharset());
    String json2 =
        StreamUtils.copyToString(
            new ClassPathResource("canvasCourse2.json").getInputStream(), Charset.defaultCharset());
    String json3 =
        StreamUtils.copyToString(
            new ClassPathResource("canvasCourse3.json").getInputStream(), Charset.defaultCharset());
    HttpUrl linkUrl = mockBackEnd.url("/paging");
    mockBackEnd.enqueue(
        new MockResponse()
            .setBody(json1)
            .addHeader("Content-Type", "application/json")
            .addHeader(Constants.CANVAS_LINK_HEADER, Link.of(linkUrl + "-1", "next").toString()));
    mockBackEnd.enqueue(
        new MockResponse().setBody(json2).addHeader("Content-Type", "application/json"));
    mockBackEnd.enqueue(
        new MockResponse().setBody(json3).addHeader("Content-Type", "application/json"));
    List<CanvasResponses.Course> usersTeachingCourses =
        canvasApi.getUsersTeachingCourses("test-user");
    assertEquals(3, usersTeachingCourses.size());
    CanvasResponses.Course course =
        usersTeachingCourses.stream().filter(c -> "1".equals(c.id())).findFirst().orElse(null);
    assertNotNull(course);
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals(
        "/users/sis_user_id:test-user/courses?per_page=100&include%5B%5D=term&enrollment_type=Teacher",
        request.getPath());
    request = mockBackEnd.takeRequest();
    assertEquals("/paging-1", request.getPath());
    request = mockBackEnd.takeRequest();
    assertEquals(
        "/users/sis_user_id:test-user/courses?per_page=100&include%5B%5D=term&enrollment_type=TA",
        request.getPath());
  }
}
