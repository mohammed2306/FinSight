package com.finsight.ingestion;

import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

public final class HttpClientHelper {

  public static final String USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

  private static final Set<String> APPROVED_EXCHANGE_HOSTS = Set.of(
    "nseindia.com",
    "www.nseindia.com",
    "nsearchives.nseindia.com",
    "bseindia.com",
    "www.bseindia.com",
    "api.bseindia.com"
  );

  private static final Set<String> APPROVED_CDN_SUFFIXES = Set.of(
    "akamaized.net",
    "cloudfront.net",
    "azureedge.net",
    "googleapis.com",
    "ctfassets.net",
    "amazonaws.com",
    "edgekey.net",
    "edgesuite.net",
    "adityabirla.com"
  );

  private static final HttpClient CLIENT = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(10))
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build();

  private HttpClientHelper() {}

  public static HttpClient client() {
    return CLIENT;
  }

  public static void validateSafeUrl(String rawUrl, String companyIrUrl)
    throws IOException {
    URI uri;
    try {
      uri = URI.create(rawUrl);
    } catch (IllegalArgumentException e) {
      throw new IOException("Malformed URL: " + rawUrl, e);
    }
    String scheme = uri.getScheme();
    if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
      throw new IOException("Unsupported URL scheme: " + scheme);
    }
    String host = uri.getHost();
    if (host == null || host.isBlank()) {
      throw new IOException("Missing host in URL");
    }
    String lowerHost = host.toLowerCase(Locale.ROOT);
    boolean allowed = APPROVED_EXCHANGE_HOSTS.stream()
      .anyMatch(h -> lowerHost.equals(h) || lowerHost.endsWith("." + h));
    if (!allowed && companyIrUrl != null && !companyIrUrl.isBlank()) {
      try {
        String irHost = URI.create(companyIrUrl).getHost();
        if (irHost != null) {
          String irBase = baseDomain(irHost.toLowerCase(Locale.ROOT));
          String targetBase = baseDomain(lowerHost);
          if (irBase.equals(targetBase)) allowed = true;
        }
      } catch (IllegalArgumentException ignored) {}
      if (
        !allowed &&
        APPROVED_CDN_SUFFIXES.stream().anyMatch(
          s -> lowerHost.equals(s) || lowerHost.endsWith("." + s)
        )
      ) {
        allowed = true;
      }
    }
    if (!allowed) {
      throw new IOException("Host not in approved domains: " + host);
    }
    InetAddress[] addrs = InetAddress.getAllByName(host);
    for (InetAddress addr : addrs) {
      if (
        addr.isAnyLocalAddress() ||
        addr.isLoopbackAddress() ||
        addr.isLinkLocalAddress() ||
        addr.isSiteLocalAddress() ||
        addr.isMulticastAddress()
      ) {
        throw new IOException("Blocked private/loopback address for host: " + host);
      }
    }
  }

  static String baseDomain(String host) {
    String[] parts = host.split("\\.");
    if (parts.length <= 2) return host;
    if (
      parts.length >= 3 &&
      parts[parts.length - 1].length() == 2 &&
      Set.of("co", "com", "org", "in", "net", "ac").contains(
        parts[parts.length - 2]
      )
    ) {
      return (
        parts[parts.length - 3] +
        "." +
        parts[parts.length - 2] +
        "." +
        parts[parts.length - 1]
      );
    }
    return parts[parts.length - 2] + "." + parts[parts.length - 1];
  }

  public static HttpResponse<byte[]> getWithRetry(
    String url,
    Map<String, String> headers,
    String companyIrUrl,
    int maxRetries
  ) throws IOException, InterruptedException {
    validateSafeUrl(url, companyIrUrl);
    IOException lastIo = null;
    for (int attempt = 0; attempt <= maxRetries; attempt++) {
      try {
        var req = HttpRequest.newBuilder(URI.create(url))
          .timeout(Duration.ofSeconds(15))
          .header("User-Agent", USER_AGENT)
          .GET();
        if (headers != null) headers.forEach(req::header);
        HttpResponse<byte[]> res = CLIENT.send(
          req.build(),
          HttpResponse.BodyHandlers.ofByteArray()
        );
        if (res.statusCode() == 429 || res.statusCode() >= 500) {
          if (attempt < maxRetries) {
            Thread.sleep(600L * (attempt + 1));
            continue;
          }
        }
        return res;
      } catch (IOException e) {
        lastIo = e;
        if (attempt < maxRetries) Thread.sleep(600L * (attempt + 1));
      }
    }
    throw lastIo != null
      ? lastIo
      : new IOException("HTTP request failed for " + url);
  }

  public static void verifyPdfBytes(byte[] bytes, String url)
    throws IOException {
    if (bytes == null || bytes.length < 100) {
      throw new IOException("Empty or too-small response from " + url);
    }
    String head = new String(
      bytes,
      0,
      Math.min(bytes.length, 32),
      StandardCharsets.US_ASCII
    );
    if (!head.contains("%PDF")) {
      throw new IOException(
        "Response is not a valid PDF (missing %PDF signature) from " + url
      );
    }
  }
}
