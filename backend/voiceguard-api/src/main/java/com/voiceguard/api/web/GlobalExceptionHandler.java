package com.voiceguard.api.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
    List<Map<String, String>> issues =
        ex.getBindingResult().getFieldErrors().stream()
            .map(
                (FieldError fe) -> {
                  Map<String, String> issue = new LinkedHashMap<>();
                  issue.put("path", fe.getField());
                  issue.put(
                      "message",
                      fe.getDefaultMessage() == null ? "invalid" : fe.getDefaultMessage());
                  return issue;
                })
            .toList();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", "VALIDATION_ERROR");
    body.put("issues", issues);
    return ResponseEntity.badRequest().body(body);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", "BAD_REQUEST");
    body.put("message", ex.getMessage());
    return ResponseEntity.badRequest().body(body);
  }

  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<Map<String, Object>> handleIllegalState(IllegalStateException ex) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", "CONFLICT");
    body.put("message", ex.getMessage());
    return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex) {
    log.error("Unhandled request error", ex);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", "INTERNAL_ERROR");
    body.put("message", ex.getMessage() == null ? "Internal server error" : ex.getMessage());
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
  }
}
