package court.review;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.util.*;

public final class Comparison {
  private Comparison() {}

  public static ObjectNode compare(List<Row> inputs, String stage) {
    var report =
        obj(
            "inputs",
            inputs,
            "stage",
            stage,
            "source_submission_ids",
            inputs.stream().map(r -> r.s("submission_id")).toList());
    if (stage.equals("CUT")) {
      var pairs = arr();
      double min = 1;
      for (int i = 0; i < inputs.size(); i++)
        for (int j = 0; j < i; j++) {
          var a = inputs.get(i);
          var b = inputs.get(j);
          var union = new HashSet<JsonNode>();
          var common = new HashSet<JsonNode>();
          a.json("snapshot").get("boundaries").forEach(union::add);
          b.json("snapshot")
              .get("boundaries")
              .forEach(
                  n -> {
                    if (!union.add(n)) common.add(n);
                  });
          double score = union.isEmpty() ? 1 : (double) common.size() / union.size();
          min = Math.min(score, min);
          pairs.add(
              obj(
                  "a",
                  a.s("submitted_by"),
                  "b",
                  b.s("submitted_by"),
                  "common",
                  common.size(),
                  "union",
                  union.size(),
                  "score",
                  score));
        }
      report.set("pairs", pairs);
      report.put("minimum", min);
      return report;
    }
    var elements = new LinkedHashMap<String, ObjectNode>();
    var groups = new LinkedHashMap<String, ObjectNode>();
    var maps = new ArrayList<Map<String, String>>();
    for (var row : inputs) {
      var map = new HashMap<String, String>();
      maps.add(map);
      var occurrences = new HashMap<String, Integer>();
      for (var e : row.json("snapshot").path("elements")) {
        String span = e.get("start") + "-" + e.get("end");
        String position = span + "#" + occurrences.merge(span, 1, Integer::sum);
        var entry =
            elements.computeIfAbsent(
                position,
                k -> obj("id", "F" + (elements.size() + 1), "sources", arr(), "values", arr()));
        entry
            .withArray("sources")
            .add(
                arr()
                    .add(
                        stage.equals("RELATION")
                            ? row.s("reviewed_element_version_id")
                            : row.s("submission_id"))
                    .add(str(e, "id")));
        entry.withArray("values").add(e);
        map.put(str(e, "id"), str(entry, "id"));
      }
    }
    var aligned = arr();
    var origins = arr();
    for (var entry : elements.values()) {
      var ref = (ObjectNode) entry.get("values").get(0).deepCopy();
      ref.put("id", str(entry, "id"));
      aligned.add(ref);
      origins.add(obj("id", entry.get("id"), "sources", entry.get("sources")));
      if (stage.equals("ELEMENT")) {
        var candidates = arr();
        for (int i = 0; i < entry.get("values").size(); i++)
          candidates.add(
              obj(
                  "source",
                  entry.get("sources").get(i),
                  "result",
                  ((ObjectNode) entry.get("values").get(i).deepCopy())
                      .put("id", str(entry, "id"))));
        groups.put(str(entry, "id"), obj("candidates", candidates));
      }
    }
    report.set("elements", aligned);
    report.set("element_map", origins);
    if (stage.equals("RELATION"))
      for (int i = 0; i < inputs.size(); i++) {
        var row = inputs.get(i);
        var map = maps.get(i);
        var pending = new ArrayList<JsonNode>();
        row.json("snapshot").get("relations").forEach(pending::add);
        var occurrences = new HashMap<String, Integer>();
        while (!pending.isEmpty()) {
          int size = pending.size();
          for (var it = pending.iterator(); it.hasNext(); ) {
            var r = it.next();
            var refs = new ArrayList<String>();
            for (var o : r.get("objects")) refs.add(map.get(str(o, "object_id")));
            if (refs.contains(null)) continue;
            var ordered = new ArrayList<>(refs);
            Collections.sort(ordered);
            String signature = ordered.toString();
            String slot = signature + "#" + occurrences.merge(signature, 1, Integer::sum);
            var group =
                groups.computeIfAbsent(
                    slot, k -> obj("id", "RF" + (groups.size() + 1), "candidates", arr()));
            var result = ((ObjectNode) r.deepCopy()).put("id", str(group, "id"));
            int j = 0;
            for (var o : result.get("objects")) ((ObjectNode) o).put("object_id", refs.get(j++));
            group
                .withArray("candidates")
                .add(
                    obj(
                        "source",
                        arr().add(row.s("submission_id")).add(str(r, "id")),
                        "result",
                        result));
            map.put(str(r, "id"), str(group, "id"));
            it.remove();
          }
          require(size != pending.size(), "无法解析嵌套关系");
        }
      }
    var diffs = arr();
    for (var group : groups.values()) {
      var options = group.get("candidates");
      boolean same = options.size() == inputs.size();
      for (var opt : options) same &= opt.get("result").equals(options.get(0).get("result"));
      group.put("difference_id", "DR%02d".formatted(diffs.size() + 1));
      group.put("same", same);
      diffs.add(group);
    }
    report.set("differences", diffs);
    return report;
  }

  static void requireReason(JsonNode item, String message) {
    var reason = item.path("reason");
    if (!reason.isTextual() || reason.asText().isBlank())
      throw new Problem(400, "INVALID_BODY", message, "reason");
  }

  public static ArrayNode resolve(JsonNode report, JsonNode cmd) {
    var choices = list(cmd, "decisions");
    var groups = report.path("differences");
    require(choices.size() == groups.size(), "请处理全部比对项");
    var results = arr();
    for (var group : groups) {
      var matches = new ArrayList<JsonNode>();
      for (var choice : choices)
        if (group.get("difference_id").equals(choice.get("difference_id"))) matches.add(choice);
      require(matches.size() == 1, "差异缺少处理记录或重复处理");
      var choice = matches.getFirst();
      requireReason(choice, "请填写 " + str(group, "difference_id") + " 的裁定理由");
      String action = str(choice, "action");
      var pairs = arr();
      JsonNode selected = null;
      for (var c : group.get("candidates")) {
        pairs.add(c.get("source"));
        if (c.get("source").equals(choice.get("selected"))) selected = c.get("result");
      }
      require(pairs.equals(choice.get("candidates")), "候选来源不匹配");
      if (action.equals("ADOPT"))
        require(selected != null && selected.equals(choice.get("result")), "采纳结果须来自候选项");
      else
        require(
            (action.equals("MODIFY") || action.equals("OMIT")) && !choice.hasNonNull("selected"),
            "请选择采纳、修改或排除");
      if (!action.equals("OMIT")) {
        require(choice.path("result").isObject(), "缺少修订结果");
        results.add(choice.get("result"));
      }
    }
    return results;
  }
}
