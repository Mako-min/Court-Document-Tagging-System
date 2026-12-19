package court.annotation;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SubmissionPolicy {
  private final boolean strict;

  public SubmissionPolicy(@Value("${app.strict-graph}") boolean strict) {
    this.strict = strict;
  }

  public static void guide(JsonNode defs, boolean publish) {
    var cats = defs.path("categories");
    var names = new HashSet<String>();
    for (String c : List.of("命题", "非命题")) {
      require(cats.path(c).isArray() && (!publish || !cats.get(c).isEmpty()), "请配置" + c);
      for (var n : cats.get(c))
        require(
            n.isTextual()
                && !n.asText().isBlank()
                && n.asText().length() <= 64
                && names.add(n.asText()),
            "类型重复或无效");
    }
    var types = defs.path("relation_types");
    require(types.isObject() && (publish ? types.size() == 5 : types.size() > 0), "请核对关系类型，发布时需五类");
    var fields = types.properties().iterator();
    while (fields.hasNext()) {
      var entry = fields.next();
      var rule = entry.getValue();
      require(
          !entry.getKey().isBlank()
              && entry.getKey().length() <= 64
              && "source_to_target".equals(str(rule, "direction")),
          "关系类型或方向无效");
      var slots = list(rule, "objects");
      require(number(rule, "arity") == slots.size() && slots.size() >= 2, "关系对象数量无效");
      for (int i = 0; i < slots.size(); i++) {
        var slot = slots.get(i);
        require(
            (i == slots.size() - 1 ? "target" : "source").equals(str(slot, "role"))
                && Set.of("element", "relation", "either").contains(str(slot, "object_type")),
            "请按起点、终点配置对象");
        if (slot.has("category")) require(cats.has(str(slot, "category")), "对象类别不存在");
      }
    }
    require(defs.path("subtypes").isObject(), "缺少子类型配置");
    defs.get("subtypes")
        .properties()
        .forEach(
            e -> {
              require(
                  names.contains(e.getKey()) && e.getValue().isArray() && !e.getValue().isEmpty(),
                  "子类型未绑定有效类型");
              var seen = new HashSet<String>();
              for (var sub : e.getValue())
                require(
                    sub.isTextual()
                        && !sub.asText().isBlank()
                        && sub.asText().length() <= 64
                        && seen.add(sub.asText()),
                    "子类型无效或重复");
            });
  }

  static boolean contains(JsonNode options, JsonNode value) {
    for (var n : options) if (n.equals(value)) return true;
    return false;
  }

  public static void cuts(String body, JsonNode data) {
    int prev = 0, len = length(body);
    for (var cut : list(data, "boundaries")) {
      require(cut.isInt() && cut.intValue() > prev && cut.intValue() < len, "切割位置须递增且位于正文内部");
      prev = cut.intValue();
    }
  }

  public static void validate(
      String body, JsonNode defs, JsonNode data, boolean complete, boolean withRelations) {
    var elements = list(data, "elements");
    var index = new HashMap<String, JsonNode>();
    require(!complete || !elements.isEmpty(), "请至少标注一个要素");
    for (var e : elements) {
      String id = key(e, "id"), type = str(e, "type"), cat = str(e, "category");
      require(
          index.put(id, e) == null && contains(defs.path("categories").path(cat), e.get("type")),
          id + " 重复或类别与指南不符");
      var subs = defs.path("subtypes").path(type);
      require(
          subs.isArray() ? contains(subs, e.get("subtype")) : !e.hasNonNull("subtype"),
          id + " 子类型与指南不符");
      int a = number(e, "start"), b = number(e, "end");
      require(
          a < b && b <= length(body) && slice(body, a, b).equals(str(e, "text")),
          id + " 原文区间或文字不匹配");
    }
    if (!withRelations) return;
    var relations = list(data, "relations");
    var edges = new HashMap<String, Set<String>>();
    require(!complete || !relations.isEmpty(), "请至少建立一条关系");
    for (var r : relations) {
      var id = key(r, "id");
      require(!index.containsKey(id) && edges.put(id, new HashSet<>()) == null, id + " 标识重复");
    }
    for (var r : relations) {
      String id = str(r, "id");
      var rule = defs.path("relation_types").path(str(r, "type"));
      var objects = list(r, "objects");
      int count = rule.path("arity").asInt();
      require(
          rule.isObject()
              && str(r, "direction").equals(rule.path("direction").asText())
              && (objects.size() == count
                  || rule.path("variadic").asBoolean() && objects.size() > count),
          id + " 类型、方向或对象数量错误");
      var seen = new HashSet<String>();
      for (int i = 0; i < objects.size(); i++) {
        var o = objects.get(i);
        var slot = rule.get("objects").get(Math.max(0, i + count - objects.size()));
        String ref = key(o, "object_id"), kind = str(o, "object_type");
        require(
            seen.add(ref)
                && str(o, "role").equals(slot.path("role").asText())
                && (kind.equals(slot.path("object_type").asText())
                    || "either".equals(slot.path("object_type").asText())),
            id + " 的对象重复或角色不符：" + ref);
        if (kind.equals("element")) {
          var e = index.get(ref);
          require(
              e != null
                  && (!slot.has("category") || slot.get("category").equals(e.get("category")))
                  && (!slot.has("types") || contains(slot.get("types"), e.get("type"))),
              id + " 的要素无效：" + ref);
        } else {
          require(
              kind.equals("relation") && edges.containsKey(ref) && !id.equals(ref),
              id + " 的嵌套引用无效：" + ref);
          edges.get(id).add(ref);
        }
      }
    }
    var done = new HashSet<String>();
    var path = new HashSet<String>();
    for (var id : edges.keySet()) visit(id, edges, done, path);
  }

  private static void visit(
      String id, Map<String, Set<String>> edges, Set<String> done, Set<String> path) {
    if (done.contains(id)) return;
    require(path.size() < 100 && path.add(id), id + " 存在循环或嵌套超过 100 层");
    for (String next : edges.get(id)) visit(next, edges, done, path);
    path.remove(id);
    done.add(id);
  }

  public static void bindingsForReview(Row d, JsonNode cmd) {
    require(
        d.s("text_id").equals(key(cmd, "text_version_id"))
            && d.s("guide_version_id").equals(key(cmd, "guide_version_id")),
        "正文或指南版本不匹配");
    if (!"CUT".equals(d.s("stage")))
      require(d.s("cut_id").equals(key(cmd, "segmentation_version_id")), "统一切割版不匹配");
  }

  public static void bindings(Row d, JsonNode cmd) {
    bindingsForReview(d, cmd);
    if ("RELATION".equals(d.s("stage")))
      require(d.s("reviewed_id").equals(key(cmd, "reviewed_element_version_id")), "复核要素版本不匹配");
  }

  public void check(Row d, Row draft, Row version, Row graph, JsonNode cmd) {
    String stage = str(cmd, "stage");
    if (draft != null) revision(number(cmd, "expected_revision") == draft.i("revision"));
    stage(
        draft != null
            && stage.equals(d.s("stage"))
            && d.get("confirmed_at") != null
            && (stage.equals("CUT") || d.get("cut_id") != null)
            && (!stage.equals("RELATION") || d.get("reviewed_id") != null));
    bindings(d, cmd);
    require(
        version != null
            && d.s("set_id").equals(version.s("set_id"))
            && stage.equals(version.s("kind"))
            && d.s("td_id").equals(version.s("td_id"))
            && d.s("text_id").equals(version.s("text_id"))
            && d.s("guide_version_id").equals(version.s("guide_version_id"))
            && Objects.equals(d.get("cut_id"), version.get("cut_id")),
        "版本来源不符");
    var data = version.json("snapshot");
    require("unicode_code_point".equals(str(cmd, "offset_unit")), "请按 Unicode 码点计数");
    for (var field :
        stage.equals("CUT")
            ? List.of("boundaries")
            : stage.equals("ELEMENT") ? List.of("elements") : List.of("elements", "relations"))
      require(list(cmd, field).equals(data.path(field)), field + " 与已保存版本不符");
    if (stage.equals("CUT")) {
      cuts(d.s("body"), data);
      return;
    }
    validate(d.s("body"), d.json("definitions"), data, true, stage.equals("RELATION"));
    if (stage.equals("RELATION")) {
      require(
          version.s("version_id").equals(key(cmd, "relation_version_id"))
              && d.s("reviewed_id").equals(version.s("element_id")),
          "关系版本不符");
      if (graph == null
          || !graph.s("graph_id").equals(cmd.path("graph_version_id").asText())
          || !version.s("version_id").equals(graph.s("relation_version_id"))
          || strict && !Boolean.TRUE.equals(graph.get("format_ok")))
        throw new Problem(422, "GRAPH_MISMATCH", "关系标注已修改，请重新生成论证图示，核对后再提交。", "graph_version_id");
    }
  }
}
