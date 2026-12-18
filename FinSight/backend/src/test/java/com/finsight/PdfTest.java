package com.finsight;

import static org.junit.jupiter.api.Assertions.*;

import com.finsight.processing.Pdf;
import java.nio.file.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.jupiter.api.*;

class PdfTest {

  @org.junit.jupiter.api.io.TempDir
  Path dir;

  Pdf pdf = new Pdf();

  @Test
  void validation() throws Exception {
    var p = Files.writeString(dir.resolve("bad.pdf"), "abc");
    assertEquals(
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
      Pdf.hash(p)
    );
    assertThrows(IllegalArgumentException.class, () -> pdf.validate(p));
    Files.writeString(p, "%PDF broken");
    assertThrows(java.io.IOException.class, () -> pdf.validate(p));
    assertThrows(IllegalArgumentException.class, () ->
      pdf.validate(dir.resolve("wrong.txt"))
    );
  }

  @Test
  void pages() throws Exception {
    Path p = dir.resolve("TEST.pdf");
    try (var doc = new PDDocument()) {
      var page = new PDPage();
      doc.addPage(page);
      doc.addPage(new PDPage());
      try (var stream = new PDPageContentStream(doc, page)) {
        stream.beginText();
        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        stream.newLineAtOffset(50, 700);
        stream.showText("TEST operating cash flow");
        stream.endText();
      }
      doc.save(p.toFile());
    }
    pdf.validate(p);
    var r = pdf.process(p, null);
    assertEquals(2, r.pages().size());
    assertTrue(r.pages().get(0).text().contains("cash flow"));
    assertNotNull(r.reason());
  }

  @Test
  void encrypted() throws Exception {
    Path p = dir.resolve("encrypted.pdf");
    try (var doc = new PDDocument()) {
      doc.addPage(new PDPage());
      doc.protect(
        new org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy(
          "owner-test",
          "reader-test",
          new org.apache.pdfbox.pdmodel.encryption.AccessPermission()
        )
      );
      doc.save(p.toFile());
    }
    pdf.validate(p);
    assertTrue(pdf.process(p, null).reason().contains("Password"));
  }
}
