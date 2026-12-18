package com.finsight.ingestion;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class Storage {

  public final Path root;
  final Map<Path, String> internal =
    new java.util.concurrent.ConcurrentHashMap<>();

  public Storage(
    @org.springframework.beans.factory.annotation.Value(
      "${STORAGE_ROOT:storage}"
    ) String path
  ) throws IOException {
    root = Files.createDirectories(Path.of(path)).toRealPath();
    for (String dir : List.of("temp", "inbox", "corpus", "archive", "logs"))
      Files.createDirectories(safe(dir));
  }

  public Path safe(String rel) {
    var file = root.resolve(rel).normalize();
    if (!file.startsWith(root)) throw new IllegalArgumentException(
      "Unsafe filename"
    );
    for (Path p = file; !p.equals(root); p = p.getParent()) if (
      Files.isSymbolicLink(p)
    ) throw new IllegalArgumentException("Links not allowed");
    return file;
  }

  public String relative(Path p) {
    return root.relativize(p).toString().replace('\\', '/');
  }

  public String save(InputStream stream) throws IOException {
    var dest = safe("temp/" + UUID.randomUUID() + ".pdf");
    try (stream) {
      Files.copy(stream, dest);
    }
    return relative(dest);
  }

  public String publish(
    Path temp,
    String symbol,
    String fy,
    String quarter,
    String type,
    int version
  ) throws IOException {
    String dir = "corpus/" + symbol + "/" + fy + "/" + quarter + "/";
    String filename =
      symbol + "_" + quarter + "_" + fy + "_" + type + "_v" + version + ".pdf";
    Path dest = safe(dir + filename);
    Files.createDirectories(dest.getParent());
    if (Files.exists(dest)) dest = safe(
      dir + UUID.randomUUID() + "_" + filename
    );
    final Path published=dest;
    internal.put(dest, com.finsight.processing.Pdf.hash(temp));
    try {
      Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE);
      return relative(dest);
    } finally {
      java.util.concurrent.CompletableFuture.delayedExecutor(
        800,
        java.util.concurrent.TimeUnit.MILLISECONDS
      ).execute(() -> internal.remove(published));
    }
  }
}
