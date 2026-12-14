package edu.virginia.its.canvas.section.controller;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;

import com.nimbusds.jose.shaded.gson.internal.LinkedTreeMap;
import edu.virginia.its.canvas.lti.util.CanvasAuthenticationToken;
import edu.virginia.its.canvas.lti.util.Constants;
import edu.virginia.its.canvas.section.SectionManagementApplication;
import edu.virginia.its.canvas.section.SecurityConfig;
import edu.virginia.its.canvas.section.model.CanvasResponses.Course;
import edu.virginia.its.canvas.section.model.CanvasResponses.Term;
import edu.virginia.its.canvas.section.model.SectionDTO;
import edu.virginia.its.canvas.section.model.TermDTO;
import edu.virginia.its.canvas.section.service.SectionManagementService;
import edu.virginia.its.canvas.section.service.WaitlistedSectionService;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import uk.ac.ox.ctl.lti13.lti.Claims;
import uk.ac.ox.ctl.lti13.security.oauth2.client.lti.authentication.OidcAuthenticationToken;

@SpringBootTest
@AutoConfigureMockMvc
@ContextConfiguration(classes = {SectionManagementApplication.class, SecurityConfig.class})
class SectionManagementControllerTest {
  @MockitoBean private SectionManagementService sectionManagementService;
  @MockitoBean private WaitlistedSectionService waitlistedSectionService;

  @Autowired private MockMvc mockMvc;
  @Autowired private SessionRepository<?> sessionRepository;
  @Autowired private OAuth2AuthorizedClientService authorizedClientService;
  @Autowired private ClientRegistrationRepository clientRegistrationRepository;

  @Test
  void testController_noAuth() throws Exception {
    this.mockMvc.perform(get("/index")).andExpect(status().isForbidden());
  }

  @Test
  void testConfigController_noAuth() throws Exception {
    this.mockMvc.perform(get("/config.json")).andExpect(status().isOk());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ROLE_USER",
        "ROLE_STUDENT",
        "ROLE_OBSERVER",
        "ROLE_LIBRARIAN",
        "ROLE_DESIGNER",
        "ROLE_ADMIN"
      })
  void testController_badRoles(String role) throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add(role);
    SecurityContextHolder.getContext().setAuthentication(getToken(roles, "user", "123"));
    this.mockMvc.perform(get("/index")).andExpect(status().isForbidden());
  }

  @ParameterizedTest
  @ValueSource(strings = {"ROLE_TA", "ROLE_INSTRUCTOR"})
  void testController_goodRoles(String role) throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add(role);
    String username = "user";
    String currentCourseId = "123";
    SecurityContextHolder.getContext()
        .setAuthentication(getToken(roles, username, currentCourseId));

    Term term = new Term("sis-term-id", "Test Term", "sis-term-id");
    Course course =
        new Course(currentCourseId, "My Awesome Course", "My Course Code", "sis-course-id", term);
    List<SectionDTO> sectionDTOS = new ArrayList<>();
    TermDTO termDTO = new TermDTO("sis-term-id", "Test Term");
    SectionDTO section1 =
        new SectionDTO(
            "1",
            "sis-section-id-1",
            "Section 1",
            currentCourseId,
            "sis-course-id-123",
            termDTO,
            1,
            false,
            "",
            false,
            false,
            0);
    SectionDTO section2 =
        new SectionDTO(
            "2",
            "sis-section-id-2",
            "Section 2",
            currentCourseId,
            "sis-course-id-123",
            termDTO,
            2,
            true,
            "321",
            false,
            false,
            0);
    SectionDTO section3 =
        new SectionDTO(
            "3",
            "sis-section-id-3",
            "Section 3",
            currentCourseId,
            "sis-course-id-123",
            termDTO,
            3,
            false,
            null,
            false,
            false,
            0);
    SectionDTO section4 =
        new SectionDTO(
            "4",
            "sis-section-id-4",
            "Section 4",
            "321",
            "sis-course-id-321",
            termDTO,
            4,
            false,
            "",
            false,
            false,
            0);
    SectionDTO section5 =
        new SectionDTO(
            "5",
            "sis-section-id-5",
            "Section 5",
            "321",
            "sis-course-id-321",
            termDTO,
            5,
            true,
            currentCourseId,
            false,
            false,
            0);
    SectionDTO section6 =
        new SectionDTO(
            "6",
            "sis-section-id-6",
            "Section 6",
            "321",
            "sis-course-id-321",
            termDTO,
            6,
            false,
            null,
            false,
            false,
            0);
    sectionDTOS.add(section1);
    sectionDTOS.add(section2);
    sectionDTOS.add(section3);
    sectionDTOS.add(section4);
    sectionDTOS.add(section5);
    sectionDTOS.add(section6);

    when(sectionManagementService.getCourse("123")).thenReturn(course);
    when(sectionManagementService.getUsersTeachingSections(username)).thenReturn(sectionDTOS);
    this.mockMvc
        .perform(get("/index").cookie(sessionCookie(sessionRepository)))
        .andExpect(status().isOk())
        .andExpect(view().name("index"))
        .andExpect(model().attribute("courseName", course.name()))
        .andExpect(model().attribute("courseCode", course.courseCode()))
        .andExpect(model().attributeExists("currentCourseSections"))
        .andExpect(model().attribute("currentCourseSections", hasSize(3)))
        .andExpect(
            model()
                .attribute(
                    "currentCourseSections", containsInRelativeOrder(section1, section3, section2)))
        .andExpect(model().attributeExists("sectionsMap"))
        .andExpect(model().attribute("sectionsMap", aMapWithSize(1)))
        .andExpect(
            model()
                .attribute("sectionsMap", hasEntry(termDTO, List.of(section4, section5, section6))))
        .andExpect(model().attributeExists("sectionManagementForm"))
        .andExpect(
            model()
                .attribute(
                    "sectionManagementForm",
                    hasProperty("sectionsToKeep", contains("1", "3", "2"))));
  }

  @Test
  void testLaunch_noCanvasToken() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    SecurityContextHolder.getContext()
        .setAuthentication(getToken(roles, "user-without-canvas-token", "123"));
    // Users without a Canvas API token are sent to Canvas to authorize the tool first
    this.mockMvc
        .perform(get("/launch").cookie(sessionCookie(sessionRepository)))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/oauth2/authorization/section-management-canvas-api-key"));
  }

  @Test
  void testLaunch_hasCanvasToken() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    CanvasAuthenticationToken token = getToken(roles, "user-with-canvas-token", "123");
    SecurityContextHolder.getContext().setAuthentication(token);
    OAuth2AccessToken accessToken =
        new OAuth2AccessToken(
            OAuth2AccessToken.TokenType.BEARER,
            "canvas-token",
            Instant.now(),
            Instant.now().plusSeconds(3600));
    authorizedClientService.saveAuthorizedClient(
        new OAuth2AuthorizedClient(
            clientRegistrationRepository.findByRegistrationId("section-management-canvas-api-key"),
            token.getName(),
            accessToken),
        token);

    this.mockMvc
        .perform(get("/launch").cookie(sessionCookie(sessionRepository)))
        .andExpect(status().isOk())
        .andExpect(view().name("loading"));
  }

  @Test
  void testIndex_canvasUnauthorized() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    SecurityContextHolder.getContext().setAuthentication(getToken(roles, "user", "123"));
    // The request's host has to match the Canvas API base url for the library to handle the 401
    MockClientHttpRequest canvasRequest =
        new MockClientHttpRequest(
            HttpMethod.GET, URI.create("https://localhost/api/v1/courses/123"));
    when(sectionManagementService.getCourse("123"))
        .thenThrow(
            WebClientResponseException.create(
                HttpStatus.UNAUTHORIZED,
                "Unauthorized",
                HttpHeaders.EMPTY,
                new byte[0],
                StandardCharsets.UTF_8,
                canvasRequest));

    // An expired/revoked Canvas token sends the user back through the launch to reauthorize
    this.mockMvc
        .perform(get("/index").cookie(sessionCookie(sessionRepository)))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/launch"));
  }

  @Test
  void testApplyChanges_noAuth() throws Exception {
    this.mockMvc.perform(post("/apply-changes").with(csrf())).andExpect(status().isForbidden());
  }

  @Test
  void testApplyChanges_noCsrf() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    SecurityContextHolder.getContext().setAuthentication(getToken(roles, "user", "123"));
    this.mockMvc.perform(post("/apply-changes")).andExpect(status().isForbidden());
  }

  @Test
  void testApplyChanges() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    String username = "user";
    String currentCourseId = "123";
    SecurityContextHolder.getContext()
        .setAuthentication(getToken(roles, username, currentCourseId));

    List<SectionDTO> sectionDTOS = getApplyChangesSections(currentCourseId);
    SectionDTO originalSection = sectionDTOS.get(0);
    SectionDTO crosslistedSectionToRemove = sectionDTOS.get(1);
    SectionDTO crosslistedSectionToKeep = sectionDTOS.get(2);
    SectionDTO otherCourseSectionToAdd = sectionDTOS.get(3);
    when(sectionManagementService.getUsersTeachingSections(username)).thenReturn(sectionDTOS);
    when(sectionManagementService.deCrosslistSection(crosslistedSectionToRemove)).thenReturn(true);
    when(sectionManagementService.crosslistSection(otherCourseSectionToAdd, currentCourseId))
        .thenReturn(true);

    this.mockMvc
        .perform(
            post("/apply-changes")
                .with(csrf())
                .param("sectionsToKeep", "1", "3")
                .param("sectionsToAdd", "4")
                // Section 1 doesn't have a waitlist yet and section 3 has one that's being removed
                .param("waitlistsToAdd", "sis-section-id-1"))
        .andExpect(status().isOk())
        .andExpect(view().name("success"))
        .andExpect(model().attribute("sectionsToRemove", contains(crosslistedSectionToRemove)))
        .andExpect(model().attribute("sectionsToRemoveErrors", empty()))
        .andExpect(model().attribute("sectionsToAdd", contains(otherCourseSectionToAdd)))
        .andExpect(model().attribute("sectionsToAddErrors", empty()))
        .andExpect(model().attribute("waitlistedSectionsToAdd", contains(originalSection)))
        .andExpect(
            model().attribute("waitlistedSectionsToRemove", contains(crosslistedSectionToKeep)));

    // Sections that were originally created in the current course are never removed
    verify(sectionManagementService, never()).deCrosslistSection(originalSection);
    verify(waitlistedSectionService).addWaitlistSections(username, List.of(originalSection));
    verify(waitlistedSectionService)
        .removeWaitlistSections(username, List.of(crosslistedSectionToKeep));
  }

  @Test
  void testApplyChanges_errors() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    String username = "user";
    String currentCourseId = "123";
    SecurityContextHolder.getContext()
        .setAuthentication(getToken(roles, username, currentCourseId));

    List<SectionDTO> sectionDTOS = getApplyChangesSections(currentCourseId);
    SectionDTO crosslistedSectionToRemove = sectionDTOS.get(1);
    SectionDTO otherCourseSectionToAdd = sectionDTOS.get(3);
    when(sectionManagementService.getUsersTeachingSections(username)).thenReturn(sectionDTOS);
    when(sectionManagementService.deCrosslistSection(any())).thenReturn(false);
    when(sectionManagementService.crosslistSection(any(), anyString())).thenReturn(false);

    this.mockMvc
        .perform(
            post("/apply-changes")
                .with(csrf())
                .param("sectionsToKeep", "1", "3")
                .param("sectionsToAdd", "4")
                // Leave the waitlists as they are
                .param("waitlistsToAdd", "sis-section-id-3"))
        .andExpect(status().isOk())
        .andExpect(view().name("success"))
        .andExpect(
            model().attribute("sectionsToRemoveErrors", contains(crosslistedSectionToRemove)))
        .andExpect(model().attribute("sectionsToAddErrors", contains(otherCourseSectionToAdd)))
        .andExpect(model().attributeDoesNotExist("waitlistedSectionsToAdd"))
        .andExpect(model().attributeDoesNotExist("waitlistedSectionsToRemove"));

    verify(waitlistedSectionService, never()).addWaitlistSections(anyString(), anyList());
    verify(waitlistedSectionService, never()).removeWaitlistSections(anyString(), anyList());
  }

  @Test
  void testApplyChanges_sectionNotOwnedByUser() throws Exception {
    List<String> roles = new ArrayList<>();
    roles.add("ROLE_INSTRUCTOR");
    String username = "user";
    String currentCourseId = "123";
    SecurityContextHolder.getContext()
        .setAuthentication(getToken(roles, username, currentCourseId));
    when(sectionManagementService.getUsersTeachingSections(username))
        .thenReturn(getApplyChangesSections(currentCourseId));

    // Crosslisting uses a service account that can move any section, so sections the user
    // doesn't teach must be ignored even if they're submitted
    this.mockMvc
        .perform(
            post("/apply-changes")
                .with(csrf())
                .param("sectionsToKeep", "1", "2", "3")
                .param("sectionsToAdd", "999"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("sectionsToAdd", empty()));

    verify(sectionManagementService, never()).crosslistSection(any(), anyString());
    verify(sectionManagementService, never()).deCrosslistSection(any());
  }

  private List<SectionDTO> getApplyChangesSections(String currentCourseId) {
    TermDTO termDTO = new TermDTO("sis-term-id", "Test Term");
    // Originally created in the current course, so it can't be removed
    SectionDTO section1 =
        new SectionDTO(
            "1",
            "sis-section-id-1",
            "Section 1",
            currentCourseId,
            "sis-course-id-123",
            termDTO,
            1,
            false,
            null,
            true,
            false,
            0);
    SectionDTO section2 =
        new SectionDTO(
            "2",
            "sis-section-id-2",
            "Section 2",
            currentCourseId,
            "sis-course-id-123",
            termDTO,
            2,
            true,
            "321",
            true,
            false,
            0);
    SectionDTO section3 =
        new SectionDTO(
            "3",
            "sis-section-id-3",
            "Section 3",
            currentCourseId,
            "sis-course-id-123",
            termDTO,
            3,
            true,
            "321",
            true,
            true,
            4);
    SectionDTO section4 =
        new SectionDTO(
            "4",
            "sis-section-id-4",
            "Section 4",
            "321",
            "sis-course-id-321",
            termDTO,
            4,
            false,
            null,
            true,
            false,
            0);
    SectionDTO section5 =
        new SectionDTO(
            "5",
            "sis-section-id-5",
            "Section 5",
            "321",
            "sis-course-id-321",
            termDTO,
            5,
            false,
            null,
            true,
            false,
            0);
    return List.of(section1, section2, section3, section4, section5);
  }

  // A real user always has a session from the LTI login before reaching a page, and Spring Session
  // can't create one mid-render (e.g. for the form's CSRF token) once the response is committed
  private <S extends Session> Cookie sessionCookie(SessionRepository<S> repository) {
    S session = repository.createSession();
    repository.save(session);
    return new Cookie(
        "SESSION",
        Base64.getEncoder().encodeToString(session.getId().getBytes(StandardCharsets.UTF_8)));
  }

  private CanvasAuthenticationToken getToken(List<String> roles, String username, String courseId) {
    String nameAttributeKey = "sub";
    Map<String, Object> attributes = getAttributes(nameAttributeKey, username, courseId);
    OAuth2User user =
        new DefaultOAuth2User(
            AuthorityUtils.createAuthorityList("ROLE_USER"), attributes, nameAttributeKey);
    roles.add("ROLE_USER");
    OidcAuthenticationToken oidcAuthenticationToken =
        new OidcAuthenticationToken(
            user,
            AuthorityUtils.createAuthorityList(roles.toArray(String[]::new)),
            "authorizedClientRegistrationId",
            "state");
    return new CanvasAuthenticationToken(oidcAuthenticationToken);
  }

  private Map<String, Object> getAttributes(
      String nameAttributeKey, String username, String courseId) {
    Map<String, Object> attributes = new HashMap<>();
    attributes.put(nameAttributeKey, Objects.requireNonNullElse(username, "username"));
    attributes.put("https://www.instructure.com/placement", "myPlacement");
    attributes.put("email", "myEmail");
    attributes.put("name", "myName");
    attributes.put("given_name", "myGivenName");
    attributes.put("family_name", "myFamilyName");
    attributes.put("picture", "myPicture");
    attributes.put("locale", "en");
    Map<String, Object> customFields = new LinkedTreeMap<>();
    if (courseId != null) {
      customFields.put(Constants.COURSE_ID_CUSTOM_KEY, courseId);
    }
    if (username != null) {
      customFields.put(Constants.USERNAME_CUSTOM_KEY, username);
    }
    if (!customFields.isEmpty()) {
      attributes.put(Claims.CUSTOM, customFields);
    }
    return attributes;
  }
}
