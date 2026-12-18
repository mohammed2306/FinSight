package com.finsight.controller;

import java.util.*;
import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class Errors {

  @ExceptionHandler(Exception.class)
  ResponseEntity<?> error(Exception e) {
    int code =
      e instanceof IllegalArgumentException ||
      e instanceof
        org.springframework.web.bind.ServletRequestBindingException ||
      e instanceof
        org.springframework.http.converter.HttpMessageNotReadableException ||
      e instanceof org.springframework.beans.TypeMismatchException
        ? 400
        : e instanceof
              org.springframework.security.authentication.BadCredentialsException
          ? 401
          : e instanceof
                org.springframework.security.access.AccessDeniedException
            ? 403
            : e instanceof EmptyResultDataAccessException ||
                e instanceof java.io.FileNotFoundException ||
                e instanceof
                  org.springframework.web.servlet.resource.NoResourceFoundException
              ? 404
              : e instanceof DataIntegrityViolationException
                ? 409
                : e instanceof
                      org.springframework.web.multipart.MultipartException ||
                    e instanceof
                      org.springframework.web.bind.MethodArgumentNotValidException
                  ? 422
                  : 500;
    String message = switch (code) {
      case 400 -> e instanceof IllegalArgumentException
        ? e.getMessage()
        : "Invalid request fields";
      case 401 -> "Invalid username or password";
      case 403 -> "Access denied";
      case 404 -> "Record or PDF unavailable";
      case 409 -> "Duplicate or conflicting record";
      case 422 -> "Check input or file size";
      default -> "Server error. See server log";
    };
    org.slf4j.LoggerFactory.getLogger(Errors.class).warn(
      "Request failed ({})",
      code,
      e
    );
    return ResponseEntity.status(code).body(
      new Directory.Response(
        false,
        null,
        Map.of(
          "code",
          code,
          "message",
          Objects.toString(message, "Invalid request")
        ),
        java.time.Instant.now()
      )
    );
  }
}
