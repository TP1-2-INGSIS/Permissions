package com.ingsis.CNC.common;

import com.ingsis.CNC.permissions.PermissionAlreadyExistsException;
import com.ingsis.CNC.permissions.dto.ErrorResponse;
import com.ingsis.CNC.user.UsersProviderException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(PermissionAlreadyExistsException.class)
  public ResponseEntity<ErrorResponse> handlePermissionAlreadyExists(
      PermissionAlreadyExistsException ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(
            new ErrorResponse(
                "ALREADY_EXISTS",
                ex.getReason() != null ? ex.getReason() : ex.getMessage(),
                List.of()));
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
      DataIntegrityViolationException ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(new ErrorResponse("ALREADY_EXISTS", "Permission already exists", List.of()));
  }

  @ExceptionHandler(UsersProviderException.class)
  public ResponseEntity<ErrorResponse> handleUsersProvider(UsersProviderException ex) {
    // Only our own message: the cause may carry Auth0's response body.
    LOG.warn("Users provider failed: {}", ex.getMessage());
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
        .body(new ErrorResponse("USERS_PROVIDER_ERROR", ex.getMessage(), List.of()));
  }
}
