package edu.virginia.its.canvas.section.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import edu.virginia.its.canvas.section.SectionManagementApplication;
import edu.virginia.its.canvas.section.SecurityConfig;
import edu.virginia.its.canvas.section.api.BoomiApi;
import edu.virginia.its.canvas.section.model.BoomiRequests.CanvasWaitlist;
import edu.virginia.its.canvas.section.model.BoomiRequests.CanvasWaitlistStatus;
import edu.virginia.its.canvas.section.model.BoomiResponses.SisSection;
import edu.virginia.its.canvas.section.model.CanvasResponses.CanvasSection;
import edu.virginia.its.canvas.section.model.SectionDTO;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@ContextConfiguration(classes = {SectionManagementApplication.class, SecurityConfig.class})
class WaitlistedSectionServiceTest {
  @MockitoBean private BoomiApi boomiApi;

  @Autowired private WaitlistedSectionService waitlistedSectionService;

  @Test
  void testAddWaitlistSections() {
    waitlistedSectionService.addWaitlistSections(
        "user", List.of(getSection("1248_PHYS_1050-001_CGAS"), getSection("bad-sis-id")));
    // Sections whose SIS ID can't be parsed aren't sent to Boomi
    verify(boomiApi)
        .updateWaitlistsForSections(
            List.of(new CanvasWaitlist("1248", "PHYS", "1050", "001", "CGAS", true)));
  }

  @Test
  void testRemoveWaitlistSections() {
    waitlistedSectionService.removeWaitlistSections(
        "user", List.of(getSection("1248_PHYS_1050-001_CGAS"), getSection("bad-sis-id")));
    verify(boomiApi)
        .updateWaitlistsForSections(
            List.of(new CanvasWaitlist("1248", "PHYS", "1050", "001", "CGAS", false)));
  }

  @Test
  void testGetWaitlistStatusForSections() {
    // Term 1018 is in the past and 1998 is in the future, regardless of when the test runs
    CanvasSection pastSection =
        new CanvasSection("1", "10", "Section 1", "1018_PHYS_1050-001_CGAS", null, null, 1);
    CanvasSection futureSection =
        new CanvasSection("2", "10", "Section 2", "1998_PHYS_1050-002_CGAS", null, null, 2);
    CanvasSection badSection = new CanvasSection("3", "10", "Section 3", "bad", null, null, 3);
    SisSection sisSection = new SisSection("1998", "PHYS", "1050", "002", "CGAS", true, 5);
    when(boomiApi.getWaitlistStatusForSections(any())).thenReturn(List.of(sisSection));

    List<SisSection> result =
        waitlistedSectionService.getWaitlistStatusForSections(
            List.of(pastSection, futureSection, badSection));

    // Only sections from the current term onward are sent to Boomi
    verify(boomiApi)
        .getWaitlistStatusForSections(
            List.of(new CanvasWaitlistStatus("1998", "PHYS", "1050", "002", "CGAS")));
    assertEquals(List.of(sisSection), result);
  }

  @Test
  void testGetWaitlistStatusForSections_emptyResponse() {
    CanvasSection futureSection =
        new CanvasSection("1", "10", "Section 1", "1998_PHYS_1050-001_CGAS", null, null, 1);
    when(boomiApi.getWaitlistStatusForSections(any())).thenReturn(List.of());

    List<SisSection> result =
        waitlistedSectionService.getWaitlistStatusForSections(List.of(futureSection));

    assertTrue(result.isEmpty());
  }

  private SectionDTO getSection(String sisId) {
    SectionDTO section = new SectionDTO();
    section.setSisId(sisId);
    return section;
  }
}
