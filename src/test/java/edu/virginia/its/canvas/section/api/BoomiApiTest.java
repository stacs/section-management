package edu.virginia.its.canvas.section.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import edu.virginia.its.canvas.section.model.BoomiRequests.CanvasWaitlist;
import edu.virginia.its.canvas.section.model.BoomiRequests.CanvasWaitlistStatus;
import edu.virginia.its.canvas.section.model.BoomiResponses.SisSection;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.*;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.StreamUtils;

@SpringBootTest
class BoomiApiTest {
  static MockWebServer mockBackEnd;

  @Autowired private BoomiApi boomiApi;

  @Autowired Environment environment;

  @DynamicPropertySource
  static void setupUrl(DynamicPropertyRegistry registry) {
    registry.add(
        "ltitool.boomi.url", () -> String.format("http://localhost:%s", mockBackEnd.getPort()));
  }

  @BeforeAll
  static void init() throws IOException {
    mockBackEnd = new MockWebServer();
    mockBackEnd.start();
  }

  @AfterAll
  static void tearDown() throws IOException {
    mockBackEnd.shutdown();
  }

  @Test
  void testGetWaitlistStatusForSections() throws Exception {
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("waitlistStatus.json").getInputStream(),
            Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    List<SisSection> waitlistStatusList =
        boomiApi.getWaitlistStatusForSections(
            List.of(new CanvasWaitlistStatus("1238", "AAS", "1010", "100", "CGAS")));
    assertEquals(1, waitlistStatusList.size());
    SisSection sisSection = waitlistStatusList.get(0);
    assertNotNull(sisSection);
    assertEquals("CGAS", sisSection.academicGroup());
    assertEquals("AAS", sisSection.subject());
    assertEquals("1010", sisSection.catalogNumber());
    assertEquals("100", sisSection.classSection());
    assertEquals("1238", sisSection.term());
    assertFalse(sisSection.hasWaitlist());
    assertEquals("1238_AAS_1010-100_CGAS", sisSection.getSisSectionId());
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("1234!#{aBCd", request.getHeader("X-API-KEY"));
    JSONAssert.assertEquals(
        """
        {"classes": [
          {"strm": "1238", "subject": "AAS", "catalog_num": "1010", "class_section": "100",
           "acad_group": "CGAS"}
        ]}
        """,
        request.getBody().readUtf8(),
        true);
  }

  @Test
  void testGetWaitlistStatusForSections_waitlisted() throws Exception {
    String json =
        StreamUtils.copyToString(
            new ClassPathResource("waitlistStatusWaitlisted.json").getInputStream(),
            Charset.defaultCharset());
    mockBackEnd.enqueue(
        new MockResponse().setBody(json).addHeader("Content-Type", "application/json"));
    List<SisSection> waitlistStatusList =
        boomiApi.getWaitlistStatusForSections(
            List.of(new CanvasWaitlistStatus("1238", "AAS", "1010", "100", "CGAS")));
    assertEquals(1, waitlistStatusList.size());
    SisSection sisSection = waitlistStatusList.get(0);
    assertTrue(sisSection.hasWaitlist());
    assertEquals(3, sisSection.numberOfWaitlistStudents());
    mockBackEnd.takeRequest();
  }

  @Test
  void testUpdateWaitlistsForSections() throws Exception {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(200));
    boomiApi.updateWaitlistsForSections(
        List.of(
            new CanvasWaitlist("1238", "AAS", "1010", "100", "CGAS", true),
            new CanvasWaitlist("1238", "AAS", "1010", "200", "CGAS", false)));
    RecordedRequest request = mockBackEnd.takeRequest();
    assertEquals("POST", request.getMethod());
    assertEquals("/ws/rest/uvacanvas/canvasWaitlist", request.getPath());
    assertEquals("1234!#{aBCd", request.getHeader("X-API-KEY"));
    // Boomi expects the waitlist Boolean to be a String
    JSONAssert.assertEquals(
        """
        {"waitlists": [
          {"strm": "1238", "subject": "AAS", "catalog_num": "1010", "class_section": "100",
           "acad_group": "CGAS", "waitlist": "true"},
          {"strm": "1238", "subject": "AAS", "catalog_num": "1010", "class_section": "200",
           "acad_group": "CGAS", "waitlist": "false"}
        ]}
        """,
        request.getBody().readUtf8(),
        true);
  }

  @Test
  void testUpdateWaitlistsForSections_multipleRequests() throws Exception {
    // The test config sets maxSectionsPerRequest to 5
    List<CanvasWaitlist> waitlists = new ArrayList<>();
    for (int i = 1; i <= 6; i++) {
      waitlists.add(new CanvasWaitlist("1238", "AAS", "1010", "10" + i, "CGAS", true));
    }
    mockBackEnd.enqueue(new MockResponse().setResponseCode(200));
    mockBackEnd.enqueue(new MockResponse().setResponseCode(200));
    boomiApi.updateWaitlistsForSections(waitlists);
    assertEquals(5, countSections(mockBackEnd.takeRequest()));
    assertEquals(1, countSections(mockBackEnd.takeRequest()));
  }

  @Test
  void testUpdateWaitlistsForSections_errorResponse() throws Exception {
    mockBackEnd.enqueue(new MockResponse().setResponseCode(500).setBody("Server error"));
    assertDoesNotThrow(
        () ->
            boomiApi.updateWaitlistsForSections(
                List.of(new CanvasWaitlist("1238", "AAS", "1010", "100", "CGAS", true))));
    mockBackEnd.takeRequest();
  }

  @Test
  void testUpdateWaitlistsForSections_empty() {
    int requestCount = mockBackEnd.getRequestCount();
    boomiApi.updateWaitlistsForSections(List.of());
    assertEquals(requestCount, mockBackEnd.getRequestCount());
  }

  private int countSections(RecordedRequest request) {
    return request.getBody().readUtf8().split("\"strm\"", -1).length - 1;
  }
}
