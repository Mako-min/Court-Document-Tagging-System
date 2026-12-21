package court;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class TabSessionsTest {
  private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

  private TabSessions browser() {
    var session = new MockHttpSession();
    session.setMaxInactiveInterval(3600);
    return new TabSessions(session);
  }

  @Test
  void loginAndLogoutAreIndependentEvenForTheSameUser() {
    var tabs = browser();
    String first = tabs.login("ADMIN", START);
    String second = tabs.login("ADMIN", START);
    String reviewer = tabs.login("C", START);
    assertNotEquals(first, second);
    assertNull(browser().resolve(first, START));
    tabs.logout(second);
    assertNull(tabs.resolve(second, START));
    assertEquals("ADMIN", tabs.resolve(first, START));
    assertEquals("C", tabs.resolve(reviewer, START));
  }

  @Test
  void activityOnlyRenewsTheCurrentTab() {
    var tabs = browser();
    String a = tabs.login("A", START);
    String b = tabs.login("B", START);
    assertEquals("A", tabs.resolve(a, START.plusSeconds(3500)));
    assertNull(tabs.resolve(b, START.plusSeconds(3600)));
    assertEquals("A", tabs.resolve(a, START.plusSeconds(3600)));
  }

  @Test
  void passwordChangeRevokesOnlyTheAffectedUsersLogins() {
    var tabs = browser();
    String first = tabs.login("A", START);
    String second = tabs.login("A", START);
    String b = tabs.login("B", START);
    tabs.revokeUser("A");
    assertNull(tabs.resolve(first, START));
    assertNull(tabs.resolve(second, START));
    assertEquals("B", tabs.resolve(b, START));
  }
}
