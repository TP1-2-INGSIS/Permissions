package com.ingsis.CNC.permissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ingsis.CNC.permissions.dto.CreatePermissionRequest;
import com.ingsis.CNC.permissions.dto.ShareSnippetRequest;
import java.util.List;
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
        .contains("permission.granted snippetId=" + snippetId + " userId=auth0|u1 role=OWNER");
    assertThat(MDC.get("snippetId")).isNull();
    assertThat(MDC.get("userId")).isNull();
  }

  @Test
  void createOrUpdateLogsGranted(CapturedOutput output) {
    echoSave();
    service.createOrUpdatePermission(
        new CreatePermissionRequest(snippetId, "auth0|u2", SnippetRole.READ));

    assertThat(output.getOut())
        .contains("permission.granted snippetId=" + snippetId + " userId=auth0|u2 role=READ");
  }

  @Test
  void shareLogsGrantedForTheGuest(CapturedOutput output) {
    echoSave();
    when(repository.findByUserIdAndSnippetId("owner", snippetId))
        .thenReturn(Optional.of(new SnippetPermission("owner", snippetId, SnippetRole.OWNER)));
    service.shareSnippet(new ShareSnippetRequest("owner", "guest", snippetId));

    assertThat(output.getOut())
        .contains("permission.granted snippetId=" + snippetId + " userId=guest role=READ");
  }

  @Test
  void bulkDeleteLogsCount(CapturedOutput output) {
    when(repository.findAllBySnippetId(snippetId))
        .thenReturn(
            List.of(
                new SnippetPermission("a", snippetId, SnippetRole.OWNER),
                new SnippetPermission("b", snippetId, SnippetRole.READ)));
    service.deletePermissionsForSnippet(snippetId);

    assertThat(output.getOut())
        .contains("permissions.deleted_for_snippet snippetId=" + snippetId + " count=2");
    assertThat(MDC.get("snippetId")).isNull();
  }
}
