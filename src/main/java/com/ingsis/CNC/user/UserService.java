package com.ingsis.CNC.user;

import com.ingsis.CNC.user.dto.UserSummaryResponse;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class UserService {

  private static final Logger LOG = LoggerFactory.getLogger(UserService.class);
  private static final int DEFAULT_LIMIT = 10;
  private static final int MAX_LIMIT = 100;

  private final UserDirectory userDirectory;

  public UserService(UserDirectory userDirectory) {
    this.userDirectory = userDirectory;
  }

  public List<UserSummaryResponse> searchUsers(String search, int limit) {
    int pageSize = Math.min(limit > 0 ? limit : DEFAULT_LIMIT, MAX_LIMIT);
    String term = search != null ? search : "";
    try {
      List<UserSummaryResponse> users = userDirectory.search(term, pageSize);
      LOG.debug(
          "users.search queryLength={} limit={} results={}", term.length(), pageSize, users.size());
      return users;
    } catch (UsersProviderException e) {
      // The search text may be an email: log only its length.
      LOG.warn(
          "users.search.failed queryLength={} error={}",
          term.length(),
          e.getClass().getSimpleName());
      throw e;
    }
  }
}
