package edu.virginia.its.canvas.section.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import edu.virginia.its.canvas.section.model.BoomiResponses.SisSection;
import edu.virginia.its.canvas.section.model.CanvasResponses.CanvasSection;
import edu.virginia.its.canvas.section.model.CanvasResponses.Term;
import edu.virginia.its.canvas.section.model.SectionDTO;
import edu.virginia.its.canvas.section.model.TermDTO;
import org.junit.jupiter.api.Test;

public class SectionMapperTest {

  private final SectionMapper sectionMapper = new SectionMapper();

  @Test
  void testFrom() {
    CanvasSection canvasSection =
        new CanvasSection(
            "1", "10", "Section 1", "1248_PHYS_1050-001_CGAS", "sis-course-20", "20", 25);
    SisSection sisSection = new SisSection("1248", "PHYS", "1050", "001", "CGAS", true, 3);
    Term term = new Term("1", "Fall 2024", "1248");

    SectionDTO result = sectionMapper.from(canvasSection, sisSection, term);

    assertEquals("1", result.getId());
    assertEquals("1248_PHYS_1050-001_CGAS", result.getSisId());
    assertEquals("Section 1", result.getName());
    assertEquals("10", result.getCourseId());
    assertEquals("sis-course-20", result.getCourseSisId());
    assertEquals(new TermDTO("1248", "Fall 2024"), result.getTerm());
    assertEquals(25, result.getTotalStudents());
    assertTrue(result.isCrosslisted());
    assertEquals("20", result.getCrosslistedCourseId());
    assertTrue(result.isWaitlistDataFound());
    assertTrue(result.isWaitlist());
    assertEquals(3, result.getWaitlistStudents());
  }

  @Test
  void testFrom_noSisSection() {
    CanvasSection canvasSection =
        new CanvasSection(
            "1", "10", "Section 1", "1248_PHYS_1050-001_CGAS", "sis-course-10", null, 25);
    Term term = new Term("1", "Fall 2024", "1248");

    SectionDTO result = sectionMapper.from(canvasSection, null, term);

    assertFalse(result.isCrosslisted());
    assertNull(result.getCrosslistedCourseId());
    assertFalse(result.isWaitlistDataFound());
    assertFalse(result.isWaitlist());
    assertEquals(0, result.getWaitlistStudents());
  }

  @Test
  void testFrom_emptyCrosslistedCourseId() {
    CanvasSection canvasSection =
        new CanvasSection(
            "1", "10", "Section 1", "1248_PHYS_1050-001_CGAS", "sis-course-10", "", 25);
    Term term = new Term("1", "Fall 2024", "1248");

    SectionDTO result = sectionMapper.from(canvasSection, null, term);

    assertFalse(result.isCrosslisted());
  }
}
