package court;

import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

/** 登录标识只在签发它的 HttpSession 内有效。其他标签页的请求不续期本页的登录。 */
@Component
@SessionScope
public class TabSessions {
  public static final String HEADER = "X-Mingli-Tab";

  private record Login(String uid, Instant expiresAt) {}

  private final Map<String, Login> logins = new HashMap<>();
  private final int timeout;

  public TabSessions(HttpSession session) {
    timeout = session.getMaxInactiveInterval();
  }

  public synchronized String login(String uid, Instant now) {
    logins.values().removeIf(login -> !login.expiresAt().isAfter(now));
    String key = UUID.randomUUID().toString();
    logins.put(key, new Login(uid, now.plusSeconds(timeout)));
    return key;
  }

  public synchronized String resolve(String key, Instant now) {
    Login login = logins.get(key);
    if (login == null) return null;
    if (!login.expiresAt().isAfter(now)) {
      logins.remove(key);
      return null;
    }
    logins.put(key, new Login(login.uid(), now.plusSeconds(timeout)));
    return login.uid();
  }

  public synchronized void logout(String key) {
    logins.remove(key);
  }

  public synchronized void revokeUser(String uid) {
    logins.values().removeIf(login -> login.uid().equals(uid));
  }
}
