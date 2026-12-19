package court.learning;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import court.AccountMapper;
import court.Web.User;
import court.annotation.*;
import court.review.Comparison;
import court.task.TaskMapper;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class LearningService {
  private final LearningMapper db;

  public Object imports(User user) {
    user.check("TEACHER", "ADMIN");
    return db.imports(user.id()).stream().map(r -> r.unpack("snapshot", "object_map")).toList();
  }

  final AccountMapper accounts;
  final TaskMapper tasks;

  public LearningService(LearningMapper db, AccountMapper accounts, TaskMapper tasks) {
    this.db = db;
    this.accounts = accounts;
    this.tasks = tasks;
  }

  public ObjectNode result(User user, String id, String format) {
    var r = db.result(id, user.id());
    allow(r != null);
    if (format != null) {
      allow(!"ANNOTATOR".equals(r.s("member_role")));
      stage(r.i("complete") == 1);
      require(Set.of("json", "svg", "png").contains(format), "格式应为 json、svg 或 png");
      db.export(id("EXP"), id, user.id(), format);
      accounts.audit(user.id(), "EXPORT_" + format, id, "OK");
    }
    var data = r.json("snapshot");
    return obj(
        "format_version",
        "1.0",
        "source_document_id",
        r.s("document_id"),
        "source_task_id",
        r.s("task_id"),
        "result_version",
        id,
        "exported_at",
        now(),
        "text",
        obj(
            "version_id",
            r.s("text_id"),
            "content",
            r.s("body"),
            "offset_unit",
            "unicode_code_point"),
        "guide",
        obj(
            "guide_id",
            r.s("guide_id"),
            "version_id",
            r.s("guide_version_id"),
            "definitions",
            r.json("definitions")),
        "elements",
        data.get("elements"),
        "relations",
        data.get("relations"),
        "graph",
        obj("graph_version_id", r.s("graph_id"), "relation_version_id", r.s("relation_id")),
        "finalization",
        obj(
            "confirmed_by",
            r.s("confirmed_by"),
            "confirmed_at",
            r.s("confirmed_at").replace(" ", "T") + "Z",
            "relation_version_id",
            r.s("relation_id"),
            "element_version_ids",
            db.sources(r.s("relation_id"))));
  }

  public Object imported(User user, JsonNode data, boolean confirm) {
    user.check("TEACHER", "ADMIN");
    require("1.0".equals(str(data, "format_version")), "不支持的交换格式版本");
    for (var k : List.of("source_document_id", "source_task_id", "result_version")) key(data, k);
    var text = data.path("text");
    var guide = data.path("guide");
    var defs = guide.path("definitions");
    var graph = data.path("graph");
    var fin = data.path("finalization");
    key(text, "version_id");
    key(guide, "guide_id");
    key(guide, "version_id");
    key(graph, "graph_version_id");
    key(fin, "confirmed_by");
    try {
      java.time.OffsetDateTime.parse(str(data, "exported_at"));
      java.time.OffsetDateTime.parse(str(fin, "confirmed_at"));
    } catch (java.time.DateTimeException e) {
      throw invalid("时间");
    }
    require(
        !list(fin, "element_version_ids").isEmpty()
            && key(graph, "relation_version_id").equals(key(fin, "relation_version_id")),
        "定稿与图示来源不一致");
    require(
        "unicode_code_point".equals(str(text, "offset_unit"))
            && length(str(text, "content")) <= 100000,
        "正文长度或码点单位不符");
    SubmissionPolicy.guide(defs, false);
    SubmissionPolicy.validate(str(text, "content"), defs, data, true, true);
    if (!confirm) return obj("result", data.get("result_version"), "graph", Versions.graph(data));
    var mapping = obj();
    for (var k : List.of("elements", "relations"))
      for (var item : data.get(k)) mapping.put(str(item, "id"), id("LOCAL"));
    String id = id("IMP");
    db.addImport(id, user.id(), data.toString(), mapping.toString());
    accounts.audit(user.id(), "IMPORT_RESULT", id, "OK");
    return obj("import_id", id);
  }

  Set<String> people(JsonNode cmd, String role) {
    var members = new HashSet<String>();
    for (var n : list(cmd, "members")) {
      var u = accounts.user(n.asText());
      require(u != null && role.equals(u.s("role")), "人员角色不匹配");
      members.add(n.asText());
    }
    require(members.size() >= (role.equals("STUDENT") ? 1 : 2), "参与人数不足");
    return members;
  }

  public Object publish(User user, JsonNode cmd) {
    user.check("TEACHER");
    var source = db.imported(key(cmd, "import_id"), user.id());
    allow(source != null);
    require(cmd.path("confirmed").asBoolean(), "请先核对标准图示");
    var data = (ObjectNode) source.json("snapshot");
    data.set("standard_graph", Versions.graph(data));
    String id = id("EX");
    db.exercise(
        id, user.id(), str(cmd, "title"), source.s("import_id"), id("STD"), data.toString());
    people(cmd, "STUDENT").forEach(m -> db.member(id, m));
    accounts.audit(user.id(), "PUBLISH_EXERCISE", id, "OK");
    return obj("exercise_id", id);
  }

  public Object exercises(User user) {
    var rows = db.exercises(user.id());
    for (var r : rows) {
      String id = r.s("exercise_id");
      var standard = r.json("standard_data");
      r.remove("standard_data");
      r.put("text", standard.path("text").get("content"));
      r.put("guide", standard.get("guide"));
      if (user.id().equals(r.s("teacher"))) {
        var participants = db.progress(id);
        participants.forEach(a -> a.unpack("snapshot"));
        r.put("members", participants);
        r.put("submitted", participants.stream().filter(a -> a.get("attempt_id") != null).count());
        r.put("standard", standard);
      } else {
        var a = db.attempt(id, user.id());
        if (a != null) {
          r.put("attempt", a.unpack("snapshot"));
          if (Boolean.TRUE.equals(a.get("submitted"))) r.put("standard", standard);
        }
        if (!r.containsKey("standard")) r.remove("standard_id");
      }
    }
    return rows;
  }

  public Object answer(User user, String id, JsonNode cmd) {
    var std = db.lockExercise(id, user.id());
    allow(std != null);
    var data = parse(std);
    var old = db.attempt(id, user.id());
    stage(old == null || !Boolean.TRUE.equals(old.get("submitted")));
    int rev = number(cmd, "expected_revision");
    revision(rev == (old == null ? 0 : old.i("revision")));
    boolean submit = cmd.path("submit").asBoolean();
    var answer = obj("elements", list(cmd, "elements"), "relations", list(cmd, "relations"));
    SubmissionPolicy.validate(
        data.get("text").get("content").asText(),
        data.get("guide").get("definitions"),
        answer,
        submit,
        true);
    answer.set("graph", Versions.graph(answer));
    String attempt = id("STU");
    db.answer(attempt, id, user.id(), rev + 1, answer.toString(), submit);
    if (submit) accounts.audit(user.id(), "SUBMIT_ANSWER", attempt, "OK");
    return db.attempt(id, user.id()).unpack("snapshot");
  }

  public Object trial(User user, JsonNode cmd) {
    user.check("ADMIN");
    var text = tasks.textById(key(cmd, "text_id"));
    var guide = tasks.guide(key(cmd, "guide_version_id"));
    require(
        text != null
            && text.get("confirmed_by") != null
            && guide != null
            && guide.s("status").equals("PUBLISHED"),
        "请核对指南与文书");
    String id = id("TRIAL");
    db.trial(id, user.id(), text.s("text_id"), guide.s("version_id"));
    people(cmd, "ANNOTATOR").forEach(uid -> db.participant(id, uid));
    return obj("trial_id", id);
  }

  public Object trials(User user) {
    var rows = db.trials(user.id());
    for (var r : rows) {
      r.unpack("definitions", "snapshot", "calibration");
      if (!user.id().equals(r.s("creator"))) {
        r.remove("calibration");
        continue;
      }
      var inputs = db.trialInputs(r.s("trial_id"));
      inputs.forEach(s -> s.unpack("snapshot"));
      r.put("count", inputs.size());
      if (inputs.size() >= 2) {
        r.put("elements", Comparison.compare(inputs, "ELEMENT"));
        r.put("relations", Comparison.compare(inputs, "RELATION"));
      }
    }
    return rows;
  }

  public void trialAction(User user, String id, JsonNode cmd) {
    var r =
        db.trials(user.id()).stream()
            .filter(t -> id.equals(t.s("trial_id")))
            .findFirst()
            .orElse(null);
    allow(r != null);
    if (user.id().equals(r.s("creator"))) {
      var inputs = db.trialInputs(id);
      require(inputs.size() >= 2, "至少需要两份试标提交");
      revision(
          db.calibrate(
                  id,
                  user.id(),
                  obj(
                          "comment",
                          str(cmd, "comment"),
                          "time",
                          now(),
                          "sources",
                          inputs.stream().map(s -> s.s("submission_id")).toList())
                      .toString())
              == 1);
    } else {
      require(cmd.path("ack").asBoolean(), "请先确认指南");
      SubmissionPolicy.validate(r.s("body"), r.json("definitions"), cmd, true, true);
      revision(
          db.trialSubmit(
                  id,
                  user.id(),
                  id("TRIALSUB"),
                  obj(
                          "elements",
                          cmd.get("elements"),
                          "relations",
                          cmd.get("relations"),
                          "ack",
                          now())
                      .toString())
              == 1);
    }
  }
}
