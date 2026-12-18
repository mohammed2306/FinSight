package com.finsight.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finsight.service.Db;
import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.*;

@Configuration
@EnableMethodSecurity
public class Security {

  @Bean
  BCryptPasswordEncoder encoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  org.springframework.boot.ApplicationRunner bootstrap(
    Db db,
    BCryptPasswordEncoder encoder
  ) {
    return args -> {
      if (db.count("select count(*) from users where role='ADMIN'") == 0) {
        String pass = System.getenv("ADMIN_BOOTSTRAP_PASSWORD");
        validate(pass);
        db.update(
          "insert into users(username,password_hash,role) values('admin',?,'ADMIN')",
          encoder.encode(pass)
        );
      }
    };
  }

  public static void validate(String password) {
    if (
      password == null ||
      password.length() < 12 ||
      password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
    ) throw new IllegalArgumentException(
      "Set a password of at least 12 characters and at most 72 bytes (ADMIN_BOOTSTRAP_PASSWORD for initial setup)"
    );
  }

  void fail(
    jakarta.servlet.http.HttpServletResponse response,
    int code,
    ObjectMapper json
  ) throws java.io.IOException {
    response.setStatus(code);
    response.setContentType("application/json");
    json.writeValue(
      response.getOutputStream(),
      Map.of(
        "success",
        false,
        "timestamp",
        java.time.Instant.now(),
        "error",
        Map.of(
          "code",
          code,
          "message",
          code == 401 ? "Sign in required" : "Access denied or expired session"
        )
      )
    );
  }

  @Bean
  SecurityFilterChain chain(
    HttpSecurity http,
    ObjectMapper mapper
  ) throws Exception {
    return http
      .logout(l -> l.disable())
      .requestCache(c -> c.disable())
      .headers(h -> h.frameOptions(f -> f.sameOrigin()))
      .authorizeHttpRequests(a ->
        a
          .requestMatchers(
            "/api/v1/health",
            "/api/v1/auth/csrf",
            "/api/v1/auth/login",
            "/error",
            "/",
            "/index.html",
            "/assets/**"
          )
          .permitAll()
          .requestMatchers("/api/v1/ingestion/**", "/api/v1/admin/**")
          .hasRole("ADMIN")
          .requestMatchers(HttpMethod.GET, "/api/v1/**")
          .authenticated()
          .requestMatchers("/api/v1/auth/logout", "/api/v1/analytics/compare", "/api/v1/search/saved/**")
          .authenticated()
          .anyRequest()
          .hasRole("ADMIN")
      )
      .exceptionHandling(e ->
        e
          .authenticationEntryPoint((req, res, ex) -> fail(res, 401, mapper))
          .accessDeniedHandler((req, res, ex) -> fail(res, 403, mapper))
      )
      .build();
  }
}
