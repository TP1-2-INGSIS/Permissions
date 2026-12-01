package com.ingsis.CNC.permissions;

import com.ingsis.CNC.permissions.dto.CreatePermissionRequest;
import com.ingsis.CNC.permissions.dto.PermissionCheckResponse;
import com.ingsis.CNC.permissions.dto.ShareSnippetRequest;
import com.ingsis.CNC.permissions.dto.SnippetPermissionItem;
import com.ingsis.CNC.permissions.dto.SnippetPermissionResponse;
import com.ingsis.CNC.permissions.dto.UserPermissionItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SnippetPermissionService {

  private static final Logger LOG = LoggerFactory.getLogger(SnippetPermissionService.class);

  private final SnippetPermissionRepository repository;

  public SnippetPermissionService(SnippetPermissionRepository repository) {
    this.repository = repository;
  }

  @Transactional
  public SnippetPermissionResponse createPermission(CreatePermissionRequest request) {
    if (repository.findByUserIdAndSnippetId(request.userId(), request.snippetId()).isPresent()) {
      throw new PermissionAlreadyExistsException("Permission already exists");
    }
    SnippetRole role = request.effectiveRole() != null ? request.effectiveRole() : SnippetRole.READ;
    SnippetPermission permission =
        new SnippetPermission(request.userId(), request.snippetId(), role);
    SnippetPermission saved = repository.save(permission);
    logGranted(saved, true);
    return toResponse(saved);
  }

  public List<SnippetPermissionItem> getPermissionItems(String userId, SnippetRole role) {
    List<SnippetPermission> permissions;
    if (role != null) {
      permissions = repository.findAllByUserIdAndRole(userId, role);
    } else {
      permissions = repository.findAllByUserId(userId);
    }
    return permissions.stream()
        .map(p -> new SnippetPermissionItem(p.getSnippetId(), p.getRole()))
        .toList();
  }

  public PermissionCheckResponse checkPermission(
      String userId, UUID snippetId, PermissionAction action) {
    Optional<SnippetPermission> permissionOpt =
        repository.findByUserIdAndSnippetId(userId, snippetId);
    if (permissionOpt.isEmpty()) {
      return new PermissionCheckResponse(false, null);
    }

    SnippetRole role = permissionOpt.get().getRole();
    PermissionAction effectiveAction = action != null ? action : PermissionAction.READ;
    boolean allowed = false;
    if (role == SnippetRole.OWNER) {
      allowed = true;
    } else if (role == SnippetRole.READ) {
      allowed = (effectiveAction == PermissionAction.READ);
    }

    return new PermissionCheckResponse(allowed, role);
  }

  public List<UserPermissionItem> getUsersOfSnippet(UUID snippetId) {
    return repository.findAllBySnippetId(snippetId).stream()
        .map(p -> new UserPermissionItem(p.getUserId(), p.getRole()))
        .toList();
  }

  @Transactional
  public void deletePermissionsForSnippet(UUID snippetId) {
    long count = repository.deleteAllBySnippetId(snippetId);
    withSnippetId(
        snippetId,
        () -> LOG.info("permissions.deleted_for_snippet snippetId={} count={}", snippetId, count));
  }

  @Transactional
  public SnippetPermissionResponse createOrUpdatePermission(CreatePermissionRequest request) {
    SnippetRole role = request.effectiveRole() != null ? request.effectiveRole() : SnippetRole.READ;
    Optional<SnippetPermission> existing =
        repository.findByUserIdAndSnippetId(request.userId(), request.snippetId());
    boolean changed = existing.isEmpty() || existing.get().getRole() != role;
    SnippetPermission permission =
        existing
            .map(e -> {
              e.setRole(role);
              return e;
            })
            .orElseGet(() -> new SnippetPermission(request.userId(), request.snippetId(), role));

    SnippetPermission saved = repository.save(permission);
    logGranted(saved, changed);
    return toResponse(saved);
  }

  @Transactional
  public SnippetPermissionResponse shareSnippet(ShareSnippetRequest request) {
    SnippetPermission ownerPermission =
        repository
            .findByUserIdAndSnippetId(request.ownerId(), request.snippetId())
            .orElseThrow(() ->
                new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Owner not found or has no access"));

    if (ownerPermission.getRole() != SnippetRole.OWNER) {
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN, "Only the owner can share this snippet");
    }

    Optional<SnippetPermission> existingGuest =
        repository.findByUserIdAndSnippetId(request.targetUserId(), request.snippetId());
    SnippetRole previousRole = existingGuest.map(SnippetPermission::getRole).orElse(null);
    SnippetPermission guestPermission =
        existingGuest
            .map(existing -> {
              if (existing.getRole() != SnippetRole.OWNER) {
                existing.setRole(SnippetRole.READ);
              }
              return existing;
            })
            .orElseGet(() ->
                new SnippetPermission(
                    request.targetUserId(), request.snippetId(), SnippetRole.READ));

    SnippetPermission saved = repository.save(guestPermission);
    logGranted(saved, previousRole != saved.getRole());
    return toResponse(saved);
  }

  public List<UUID> getSnippetIdsByUser(String userId, SnippetRole role) {
    List<SnippetPermission> permissions;
    if (role != null) {
      permissions = repository.findAllByUserIdAndRole(userId, role);
    } else {
      permissions = repository.findAllByUserId(userId);
    }
    return permissions.stream().map(SnippetPermission::getSnippetId).toList();
  }

  public Optional<SnippetPermissionResponse> getPermission(String userId, UUID snippetId) {
    return repository.findByUserIdAndSnippetId(userId, snippetId).map(this::toResponse);
  }

  public boolean canRead(String userId, UUID snippetId) {
    return repository.findByUserIdAndSnippetId(userId, snippetId).isPresent();
  }

  public boolean canWrite(String userId, UUID snippetId) {
    return repository
        .findByUserIdAndSnippetId(userId, snippetId)
        .map(p -> p.getRole() == SnippetRole.OWNER)
        .orElse(false);
  }

  private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9|._-]{1,128}$");

  /** The beneficiary, never the caller (unknown here): ids that look like emails are redacted. */
  private static String safeUserId(String userId) {
    return userId != null && SAFE_ID.matcher(userId).matches() ? userId : "redacted";
  }

  private static void logGranted(SnippetPermission permission, boolean changed) {
    UUID snippetId = permission.getSnippetId();
    String target = safeUserId(permission.getUserId());
    if (changed) {
      withSnippetId(
          snippetId,
          () ->
              LOG.info(
                  "permission.granted snippetId={} targetUserId={} role={}",
                  snippetId,
                  target,
                  permission.getRole()));
    } else {
      withSnippetId(
          snippetId,
          () ->
              LOG.debug(
                  "permission.unchanged snippetId={} targetUserId={} role={}",
                  snippetId,
                  target,
                  permission.getRole()));
    }
  }

  /** Sets MDC snippetId for the action and restores the previous value afterwards. */
  private static void withSnippetId(UUID snippetId, Runnable action) {
    String previous = MDC.get("snippetId");
    MDC.put("snippetId", String.valueOf(snippetId));
    try {
      action.run();
    } finally {
      if (previous == null) {
        MDC.remove("snippetId");
      } else {
        MDC.put("snippetId", previous);
      }
    }
  }

  private SnippetPermissionResponse toResponse(SnippetPermission permission) {
    return new SnippetPermissionResponse(
        permission.getId(),
        permission.getUserId(),
        permission.getSnippetId(),
        permission.getRole(),
        permission.getCreatedAt());
  }
}
