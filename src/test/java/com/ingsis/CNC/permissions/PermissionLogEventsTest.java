package com.ingsis.CNC.permissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.CNC.permissions.dto.CreatePermissionRequest;
import com.ingsis.CNC.permissions.dto.ShareSnippetRequest;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class PermissionLogEventsTest {

  private final SnippetPermissionRepository repository = mock(SnippetPermissionRepository.class);
  private final SnippetPermissionService service = new SnippetPermissionService(repository);
  private final UUID snippetId = UUID.randomUUID();

  private void echoSave() {
    when(repository.save(any(SnippetPermission.class))).thenAnswer(i -> i.getArgument(0));
  }

  @Test
  void createLogsGrantedWithRole(CapturedOutput output) {
    echoSave();
    service.createPermission(new CreatePermissionRequest(snippetId, "auth0|u1", SnippetRole.OWNER));

    assertThat(output.getOut())
        .contains(
            "permission.granted snippetId=" + snippetId + " targetUserId=auth0|u1 role=OWNER");
    assertThat(MDC.get("snippetId")).isNull();
    assertThat(MDC.get("userId")).isNull();
  }

  @Test
  void createOrUpdateLogsGranted(CapturedOutput output) {
    echoSave();
    service.createOrUpdatePermission(
        new CreatePermissionRequest(snippetId, "auth0|u2", SnippetRole.READ));

    assertThat(output.getOut())
        .contains("permission.granted snippetId=" + snippetId + " targetUserId=auth0|u2 role=READ");
  }

  @Test
  void shareLogsGrantedForTheGuest(CapturedOutput output) {
    echoSave();
    when(repository.findByUserIdAndSnippetId("owner", snippetId))
        .thenReturn(Optional.of(new SnippetPermission("owner", snippetId, SnippetRole.OWNER)));
    service.shareSnippet(new ShareSnippetRequest("owner", "guest", snippetId));

    assertThat(output.getOut())
        .contains("permission.granted snippetId=" + snippetId + " targetUserId=guest role=READ");
  }

  @Test
  void bulkDeleteLogsCount(CapturedOutput output) {
    when(repository.deleteAllBySnippetId(snippetId)).thenReturn(2L);
    service.deletePermissionsForSnippet(snippetId);

    assertThat(output.getOut())
        .contains("permissions.deleted_for_snippet snippetId=" + snippetId + " count=2");
    assertThat(MDC.get("snippetId")).isNull();
  }

  @Test
  void emailLikeTargetIsRedactedAndNoUserIdInTheMdc(CapturedOutput output) {
    echoSave();
    service.createPermission(
        new CreatePermissionRequest(snippetId, "someone@example.com", SnippetRole.READ));

    assertThat(output.getOut())
        .contains("targetUserId=redacted")
        .doesNotContain("someone@example.com");
  }

  @Test
  void createOrUpdateWithSameRoleDoesNotLogGranted(CapturedOutput output) {
    echoSave();
    when(repository.findByUserIdAndSnippetId("auth0|u3", snippetId))
        .thenReturn(Optional.of(new SnippetPermission("auth0|u3", snippetId, SnippetRole.READ)));
    service.createOrUpdatePermission(
        new CreatePermissionRequest(snippetId, "auth0|u3", SnippetRole.READ));

    assertThat(output.getOut()).doesNotContain("permission.granted");
  }

  @Test
  void createOrUpdateWithNewRoleLogsGranted(CapturedOutput output) {
    echoSave();
    when(repository.findByUserIdAndSnippetId("auth0|u3", snippetId))
        .thenReturn(Optional.of(new SnippetPermission("auth0|u3", snippetId, SnippetRole.READ)));
    service.createOrUpdatePermission(
        new CreatePermissionRequest(snippetId, "auth0|u3", SnippetRole.OWNER));

    assertThat(output.getOut()).contains("permission.granted").contains("role=OWNER");
  }

  @Test
  void previousSnippetIdInTheMdcIsRestored() {
    echoSave();
    MDC.put("snippetId", "outer");
    try {
      service.createPermission(
          new CreatePermissionRequest(snippetId, "auth0|u1", SnippetRole.READ));
      assertThat(MDC.get("snippetId")).isEqualTo("outer");
    } finally {
      MDC.remove("snippetId");
    }
  }
}
