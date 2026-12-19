package court;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class Common {
  public static final ObjectMapper JSON =
      new ObjectMapper()
          .findAndRegisterModules()
          .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

  public static String id(String prefix) {
    return prefix + "-" + UUID.randomUUID().toString().replace("-", "");
  }

  public static Instant now() {
    return Instant.now().truncatedTo(ChronoUnit.MILLIS);
  }

  public static ObjectNode obj(Object... pairs) {
    ObjectNode o = JSON.createObjectNode();
    for (int i = 0; i < pairs.length; i += 2)
      o.set((String) pairs[i], JSON.valueToTree(pairs[i + 1]));
    return o;
  }

  public static ArrayNode arr() {
    return JSON.createArrayNode();
  }

  public static JsonNode parse(String s) {
    if (s == null) return NullNode.instance;
    try {
      return JSON.readTree(s);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  public static String hash(byte[] data) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  public static String digest(JsonNode n) {
    var sorted = JSON.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    try {
      return hash(sorted.writeValueAsBytes(JSON.convertValue(n, Object.class)));
    } catch (Exception e) {
      throw invalid("body");
    }
  }

  public static int length(String s) {
    return s.codePointCount(0, s.length());
  }

  public static String slice(String text, int start, int end) {
    require(start >= 0 && end > start && end <= length(text), "区间不在正文内");
    return text.substring(text.offsetByCodePoints(0, start), text.offsetByCodePoints(0, end));
  }

  public static String str(JsonNode n, String field) {
    if (n == null || !n.path(field).isTextual() || n.get(field).asText().isBlank())
      throw invalid(field);
    return n.get(field).asText();
  }

  public static String key(JsonNode n, String field) {
    String s = str(n, field);
    if (!s.matches("[a-zA-Z0-9_-]{1,64}")) throw invalid(field);
    return s;
  }

  public static int number(JsonNode n, String field) {
    if (!n.path(field).isInt() || n.get(field).intValue() < 0) throw invalid(field);
    return n.get(field).intValue();
  }

  public static ArrayNode list(JsonNode n, String field) {
    if (!n.path(field).isArray()) throw invalid(field);
    return (ArrayNode) n.get(field);
  }

  public static void allow(boolean ok) {
    if (!ok) throw new Problem(403, "ACCESS_DENIED", "无权访问此资源");
  }

  public static void stage(boolean ok) {
    if (!ok) throw new Problem(409, "STAGE_NOT_READY", "阶段未开放，请核对指南确认、统一切割与要素复核状态");
  }

  public static void revision(boolean ok) {
    if (!ok) throw new Problem(409, "STALE_REVISION", "版本已更新，请保留输入并重新核对");
  }

  public static void require(boolean ok, String msg) {
    if (!ok) throw new Problem(422, "INVALID_REFERENCE", msg);
  }

  public static Problem invalid(String field) {
    return new Problem(400, "INVALID_BODY", "缺少字段或格式不正确：" + field, field);
  }

  public static Problem missing() {
    return new Problem(404, "NOT_FOUND", "暂未找到记录，请稍后查询或使用原请求重试");
  }

  public static class Problem extends RuntimeException {
    public final int status;
    public final String code, field;

    public Problem(int status, String code, String message) {
      this(status, code, message, null);
    }

    public Problem(int status, String code, String message, String field) {
      super(message);
      this.code = code;
      this.field = field;
      this.status = status;
    }
  }

  public static class Row extends LinkedHashMap<String, Object> {
    public String s(String k) {
      return Objects.toString(get(k), null);
    }

    public int i(String k) {
      return get(k) == null
          ? 0
          : get(k) instanceof Boolean b ? (b ? 1 : 0) : ((Number) get(k)).intValue();
    }

    public JsonNode json(String k) {
      return parse(s(k));
    }

    public Row unpack(String... fields) {
      for (String f : fields) if (get(f) != null) put(f, json(f));
      return this;
    }
  }
}
