package com.finsight.processing;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

@Component
public class Pdf implements DocumentProcessor {

  @org.springframework.beans.factory.annotation.Value("${MAX_MB:100}")
  public int max = 100;

  // Streaming digest uses O(bytes) time and O(1) auxiliary space.
  public static String hash(Path path) throws IOException {
    try (var in = Files.newInputStream(path)) {
      var md = MessageDigest.getInstance("SHA-256");
      try (var digest = new DigestInputStream(in, md)) {
        digest.transferTo(OutputStream.nullOutputStream());
      }
      return HexFormat.of().formatHex(md.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public void validate(Path path) throws IOException {
    if (
      !path.toString().toLowerCase(Locale.ROOT).endsWith(".pdf") ||
      Files.size(path) > max * 1048576L
    ) throw new IllegalArgumentException("Expected PDF within size limit");
    try (var in = Files.newInputStream(path)) {
      if (
        !Arrays.equals(
          in.readNBytes(4),
          "%PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII)
        )
      ) throw new IllegalArgumentException("Invalid PDF signature");
    }
    try (var doc = Loader.loadPDF(path.toFile())) {
      if (doc.getNumberOfPages() < 1) throw new IllegalArgumentException(
        "No pages"
      );
    } catch (InvalidPasswordException e) {
      org.slf4j.LoggerFactory.getLogger(Pdf.class).warn(
        "Encrypted document requires review"
      );
    }
  }

  public ProcessingResult process(
    Path file,
    FilingContext ctx
  ) throws IOException {
    var pages = new ArrayList<PageText>();
    String reason = null;
    try (var doc = Loader.loadPDF(file.toFile())) {
      if (doc.isEncrypted()) return new ProcessingResult(
        null,
        pages,
        "Encrypted PDF"
      );
      var stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      for (int i = 1; i <= doc.getNumberOfPages(); i++) {
        stripper.setStartPage(i);
        stripper.setEndPage(i);
        String text = stripper.getText(doc);
        if (text.strip().length() < 20) reason =
          "Possibly scanned; OCR not supported";
        pages.add(new PageText(i, text));
      }
      return new ProcessingResult(
        doc.getDocumentInformation().getTitle(),
        pages,
        reason
      );
    } catch (InvalidPasswordException e) {
      return new ProcessingResult(null, pages, "Password protected PDF");
    }
  }
}
