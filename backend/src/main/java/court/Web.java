package court;

import static court.Common.*;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
@RestController
@RequestMapping("/api")
public class Web implements WebMvcConfigurer, HandlerInterceptor {
  private final AccountMapper accounts;
  private final JdbcTemplate jdbc;
  private final TabSessions tabs;

  public Web(AccountMapper accounts, JdbcTemplate jdbc, TabSessions tabs) {
    this.accounts = accounts;
    this.jdbc = jdbc;
    this.tabs = tabs;
  }

  public static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

  public record User(String id, String name, String role) {
    public boolean is(String... values) {
      return Arrays.asList(values).contains(role);
    }

    public void check(String... values) {
      allow(is(values));
    }
  }

  static User user(Row r) {
    return new User(r.s("user_id"), r.s("display_name"), r.s("role"));
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(this).addPathPatterns("/api/**");
  }

  @Override
  public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
    res.setHeader("Cache-Control", "no-store");
    res.setHeader("X-Content-Type-Options", "nosniff");
    if (!req.getMethod().equals("GET")) allow("1".equals(req.getHeader("X-Mingli")));
    if (Set.of("/api/health", "/api/auth/login").contains(req.getRequestURI())) return true;
    String key = req.getHeader(TabSessions.HEADER);
    String uid = key == null || req.getSession(false) == null ? null : tabs.resolve(key, now());
    Row r = uid == null ? null : accounts.user(uid);
    if (r == null) throw new Problem(401, "LOGIN_REQUIRED", "请重新登录");
    req.setAttribute("user", user(r));
    return true;
  }

  private volatile boolean ready;

  @org.springframework.context.event.EventListener(
      org.springframework.boot.context.event.ApplicationReadyEvent.class)
  public void markReady() {
    ready = true;
  }

  @GetMapping("/health")
  public ResponseEntity<?> health() {
    boolean ok = ready && jdbc.queryForObject("SELECT 1", Integer.class) == 1;
    return ResponseEntity.status(ok ? 200 : 503).body(obj("ready", ok));
  }

  @PostMapping("/auth/login")
  public User login(@RequestBody JsonNode body, HttpServletResponse res) {
    var r = accounts.login(str(body, "username"));
    if (r == null || !ENCODER.matches(str(body, "password"), r.s("password_hash")))
      throw new Problem(401, "BAD_LOGIN", "账号或密码错误");
    accounts.audit(r.s("user_id"), "LOGIN", r.s("user_id"), "OK");
    res.setHeader(TabSessions.HEADER, tabs.login(r.s("user_id"), now()));
    return user(r);
  }

  @GetMapping("/auth/me")
  public User me(@RequestAttribute User user) {
    return user;
  }

  @PostMapping("/auth/logout")
  public void logout(@RequestHeader(TabSessions.HEADER) String key) {
    tabs.logout(key);
  }

  @GetMapping("/users")
  public Object users(@RequestAttribute User user) {
    user.check("ADMIN", "TEACHER", "REVIEWER");
    return accounts.users().stream()
        .filter(
            r -> user.is("ADMIN") || r.s("role").equals(user.is("TEACHER") ? "STUDENT" : "EXPERT"))
        .toList();
  }

  @GetMapping("/audit")
  public Object audit(@RequestAttribute User user) {
    user.check("ADMIN");
    return accounts.events();
  }

  public static String encode(String pw) {
    require(
        pw.length() >= 10 && pw.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
        "密码至少 10 个字符且不超过 72 字节");
    return ENCODER.encode(pw);
  }

  @PostMapping("/users")
  public Object add(@RequestAttribute User user, @RequestBody JsonNode body) {
    user.check("ADMIN");
    String role = str(body, "role"), id = id("U");
    require(
        List.of("ADMIN", "ANNOTATOR", "REVIEWER", "TEACHER", "STUDENT", "EXPERT").contains(role),
        "角色无效");
    accounts.add(id, key(body, "username"), str(body, "name"), role, encode(str(body, "password")));
    accounts.audit(user.id(), "CREATE_USER", id, "OK");
    return accounts.user(id);
  }

  @PostMapping("/auth/password")
  public void change(@RequestAttribute User user, @RequestBody JsonNode body) {
    var row = accounts.login(str(body, "username"));
    allow(
        row != null
            && user.id().equals(row.s("user_id"))
            && ENCODER.matches(str(body, "old"), row.s("password_hash")));
    accounts.password(user.id(), encode(str(body, "password")));
    tabs.revokeUser(user.id());
  }
}

@RestControllerAdvice
class Errors {
  private final AccountMapper accounts;

  Errors(AccountMapper accounts) {
    this.accounts = accounts;
  }

  @ExceptionHandler(Problem.class)
  ResponseEntity<?> problem(Problem e, HttpServletRequest request) {
    if (e.status == 403 || e.status == 401) {
      var u = (Web.User) request.getAttribute("user");
      accounts.audit(
          u == null ? "anonymous" : u.id(),
          request.getMethod(),
          request.getRequestURI().substring(0, Math.min(64, request.getRequestURI().length())),
          e.code);
    }
    return ResponseEntity.status(e.status)
        .body(obj("code", e.code, "message", e.getMessage(), "field", e.field));
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MissingServletRequestParameterException.class,
    MissingServletRequestPartException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<?> invalidBody() {
    return ResponseEntity.badRequest()
        .body(obj("code", "INVALID_BODY", "message", "请检查 JSON、参数和文件格式"));
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<?> large() {
    return ResponseEntity.status(413)
        .body(obj("code", "FILE_TOO_LARGE", "message", "单文件上限 10 MiB"));
  }

  @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
  ResponseEntity<?> conflict() {
    return ResponseEntity.status(409).body(obj("code", "DUPLICATE", "message", "已有相同记录，请核对后重试"));
  }

  @ExceptionHandler({
    org.springframework.dao.DataAccessException.class,
    org.springframework.transaction.TransactionException.class,
    java.io.IOException.class
  })
  ResponseEntity<?> failed(Exception ex) {
    LoggerFactory.getLogger(Errors.class).error("Storage failure", ex);
    return ResponseEntity.internalServerError()
        .body(obj("code", "SAVE_FAILED", "message", "存储失败，请稍后查回执或重试"));
  }
}
