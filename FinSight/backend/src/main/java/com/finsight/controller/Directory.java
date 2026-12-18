package com.finsight.controller;

import com.finsight.repository.CompanyRepository;
import java.time.Instant;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Directory {

  private final CompanyRepository companies;
  private final JdbcTemplate db;

  public Directory(CompanyRepository companies, JdbcTemplate db) {
    this.companies = companies;
    this.db = db;
  }

  record Response(
    boolean success,
    Object data,
    Object error,
    Instant timestamp
  ) {
    static Response ok(Object data) {
      return new Response(true, data, null, Instant.now());
    }
  }

  @GetMapping("/companies")
  Response list() {
    return Response.ok(companies.findAllByOrderByNameAsc());
  }

  @GetMapping("/health")
  Response health() {
    db.queryForObject("SELECT 1", Integer.class);
    return Response.ok(Map.of("status", "UP"));
  }

  @ExceptionHandler(DataAccessException.class)
  ResponseEntity<Response> unavailable(DataAccessException e) {
    LoggerFactory.getLogger(Directory.class).error("Database unavailable", e);
    return ResponseEntity.status(503).body(
      new Response(
        false,
        null,
        Map.of("code", "DATABASE_ERROR", "message", "Database unavailable"),
        Instant.now()
      )
    );
  }
}
