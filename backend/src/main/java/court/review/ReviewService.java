package court.review;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import court.AccountMapper;
import court.Web.User;
import court.annotation.*;
import court.task.TaskAccess;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ReviewService {
  private final TaskAccess access;
  private final ReviewMapper db;
  private final Versions versions;
  private final AccountMapper users;

  public ReviewService(TaskAccess access, ReviewMapper db, Versions versions, AccountMapper users) {
    this.access = access;
    this.db = db;
    this.versions = versions;
    this.users = users;
  }

  Row scope(User u, String task, String doc) {
    var d = access.review(u.id(), task, doc);
    allow(d != null);
    return d;
  }

  Row enrich(Row n) {
    n.put("replies", db.replies(n.s("note_id")));
    if (n.get("cmp_id") != null)
      n.put("report", db.comparisonById(n.s("td_id"), n.s("cmp_id")).json("report"));
    return n;
  }

  public Object expert(User user) {
    return db.expert(user.id()).stream().map(this::enrich).toList();
  }

  public Object view(User user, String task, String doc) {
    var d = scope(user, task, doc);
    String td = d.s("td_id");
    return obj(
        "document",
        d.unpack("definitions"),
        "assigned",
        db.assigned(td),
        "submitted",
        db.inputs(td, d.s("stage")).stream().map(r -> r.s("submitted_by")).toList(),
        "notes",
        db.notes(td).stream().map(this::enrich).toList(),
        "decisions",
        db.decisions(td).stream().map(r -> r.unpack("details", "receipt")).toList(),
        "comparisons",
        db.comparisons(td).stream().map(r -> r.unpack("report")).toList(),
        "result",
        d.get("decision_version") == null ? null : versions.data(d.s("decision_version")));
  }

  public Object compare(User user, String task, String doc) {
    var d = scope(user, task, doc);
    String td = d.s("td_id");
    String stage = d.s("stage");
    stage(Set.of("CUT", "ELEMENT", "RELATION").contains(stage));
    var rows = db.inputs(td, stage);
    require(rows.size() >= 2, "数据不足，至少需要两名标注员的正式提交");
    rows.forEach(r -> r.unpack("snapshot"));
    var report = Comparison.compare(rows, stage);
    String cmp = id("CMP");
    db.comparison(cmp, d, report.toString());
    rows.forEach(row -> db.input(cmp, row));
    return obj("comparison_id", cmp, "report", report, "revision", d.i("revision"));
  }

  void clear(String td) {
    require(db.notes(td).stream().noneMatch(n -> !n.s("status").equals("CLOSED")), "请先处理并落实专家意见");
  }

  public record Response(boolean created, JsonNode body) {}

  public Response decide(User user, String task, String doc, JsonNode cmd, boolean relationsOnly) {
    var d = scope(user, task, doc);
    String td = d.s("td_id"), req = key(cmd, "request_id"), hash = digest(cmd);
    var old = db.old(td, user.id(), req);
    if (old != null) {
      if (!hash.equals(old.s("request_hash")))
        throw new Problem(409, "REQUEST_CONFLICT", "请求号已用于其他裁定");
      return new Response(false, old.json("receipt"));
    }
    String stage = str(cmd, "stage");
    stage(stage.equals(d.s("stage")) && (!relationsOnly || "RELATION".equals(stage)));
    var cmp = db.comparisonById(td, key(cmd, "comparison_id"));
    revision(
        cmp != null
            && stage.equals(cmp.s("stage"))
            && cmp.i("revision") == d.i("revision")
            && d.i("revision") == number(cmd, "expected_revision"));
    clear(td);
    SubmissionPolicy.bindingsForReview(d, cmd);
    var rows = db.inputs(td, stage);
    var report = cmp.json("report");
    var sources = JSON.valueToTree(rows.stream().map(r -> r.s("submission_id")).toList());
    revision(
        sources.equals(cmd.get("source_submission_ids"))
            && sources.equals(report.get("source_submission_ids")));
    require(rows.size() >= 2 && rows.size() == db.assigned(td).size(), "仍有成员未交，请补齐再确认");
    String[] versionsIn = rows.stream().map(r -> r.s("version_id")).toArray(String[]::new);
    String id = id("DEC"), result = null, next;
    var ids = arr();
    switch (stage) {
      case "CUT" -> {
        require(report.get("minimum").asDouble() > 0.8, "最低切割一致性须严格大于 80%，请反馈并重新提交");
        Comparison.requireReason(cmd, "请填写统一切割的核对理由");
        SubmissionPolicy.cuts(d.s("body"), cmd);
        result =
            versions.save(
                d, null, "UNIFIED", null, obj("boundaries", cmd.get("boundaries")), versionsIn);
        next = "ELEMENT";
        db.advance(td, next, result, null);
      }
      case "ELEMENT" -> {
        var resolved = Comparison.resolve(report, cmd);
        for (var row : rows) {
          var elements = resolved.deepCopy();
          for (var e : elements)
            for (var origin : report.get("element_map"))
              if (origin.get("id").equals(e.get("id")))
                for (var pair : origin.get("sources"))
                  if (pair.get(0).asText().equals(row.s("submission_id")))
                    ((ObjectNode) e).put("id", pair.get(1).asText());
          var data = obj("elements", elements);
          SubmissionPolicy.validate(d.s("body"), d.json("definitions"), data, true, false);
          String el =
              versions.save(d, row.s("set_id"), "REVIEWED", null, data, row.s("version_id"));
          ids.add(el);
          db.reviewed(row.s("set_id"), el);
        }
        next = "RELATION";
        db.advance(td, next, null, null);
      }
      case "RELATION" -> {
        require(report.get("element_map").equals(cmd.get("element_map")), "要素来源映射不匹配");
        var data =
            obj("elements", report.get("elements"), "relations", Comparison.resolve(report, cmd));
        SubmissionPolicy.validate(d.s("body"), d.json("definitions"), data, true, true);
        rows.forEach(r -> ids.add(r.s("reviewed_element_version_id")));
        String el =
            versions.save(
                d,
                null,
                "FINAL_ELEMENTS",
                null,
                obj("elements", data.get("elements")),
                rows.stream().map(r -> r.s("reviewed_element_version_id")).toArray(String[]::new));
        result = versions.save(d, null, "DECIDED", el, data, versionsIn);
        next = "GRAPH";
        db.advance(td, next, null, result);
      }
      default -> throw invalid("stage");
    }
    var receipt =
        obj(
            "decision_id",
            id,
            "comparison_id",
            cmp.s("cmp_id"),
            "revision",
            d.i("revision") + 1,
            "stage",
            stage,
            "task_id",
            task,
            "document_id",
            doc,
            "source_submission_ids",
            sources,
            "element_version_ids",
            ids,
            "relation_version_id",
            next.equals("GRAPH") ? result : null,
            "status",
            stage + "_CONFIRMED",
            "next_state",
            next.equals("GRAPH") ? "GRAPH_REVIEW_PENDING" : next,
            "decided_by",
            user.id(),
            "decided_at",
            now());
    db.decide(
        id, cmp.s("cmp_id"), td, user.id(), req, hash, result, cmd.toString(), receipt.toString());
    users.audit(user.id(), "DECIDE_" + stage, id, "OK");
    return new Response(true, receipt);
  }

  public Object graph(User user, String task, String doc) {
    var d = scope(user, task, doc);
    stage("GRAPH".equals(d.s("stage")));
    return versions.generate(d.s("decision_version"));
  }

  public Object finish(User user, String task, String doc, JsonNode cmd) {
    var d = scope(user, task, doc);
    stage("GRAPH".equals(d.s("stage")));
    String td = d.s("td_id");
    clear(td);
    revision(number(cmd, "expected_revision") == d.i("revision"));
    if (cmd.path("return").asBoolean()) {
      db.advance(td, "RELATION", null, null);
      users.audit(user.id(), "RETURN_GRAPH", td, "OK");
      return obj("stage", "RELATION");
    }
    var graph = versions.graph(key(cmd, "graph_version_id"));
    require(
        graph != null
            && d.s("decision_version").equals(graph.s("relation_version_id"))
            && cmd.path("confirmed").asBoolean(),
        "请重新生成并核对裁定图示");
    String id = id("FIN");
    db.finish(id, d, graph.s("graph_id"), user.id());
    db.advance(td, "FINAL", null, d.s("decision_version"));
    users.audit(user.id(), "FINALIZE", id, "OK");
    return obj("final_id", id);
  }

  public Object note(User user, String task, String doc, JsonNode cmd) {
    var d = scope(user, task, doc);
    String td = d.s("td_id"), id = id("NOTE");
    String expert = cmd.hasNonNull("expert_id") ? key(cmd, "expert_id") : null;
    if (expert != null) {
      var u = users.user(expert);
      require(u != null && "EXPERT".equals(u.s("role")), "请指定有效专家");
    }
    var cmp = db.lastComparison(td);
    require(cmp != null, "请先创建比对批次");
    db.noteAdd(
        id,
        td,
        cmp.s("cmp_id"),
        user.id(),
        expert,
        expert == null ? "CLOSED" : "OPEN",
        str(cmd, "content"));
    return obj("note_id", id);
  }

  public void reply(User user, String id, JsonNode cmd) {
    var n = db.note(id);
    allow(n != null);
    String action = str(cmd, "action"), content = str(cmd, "content"), status = n.s("status");
    if (user.id().equals(n.s("expert_id"))) {
      stage(status.equals("OPEN"));
      require(action.equals("SUPPLEMENT") || action.equals("ANSWER"), "请选择补充或裁决");
      if (action.equals("ANSWER")) content += "\n依据：" + str(cmd, "reason");
    } else {
      allow(user.id().equals(n.s("author")));
      stage(
          status.equals("SUPPLEMENT") && action.equals("OPEN")
              || status.equals("ANSWER") && action.equals("CLOSED"));
    }
    db.respond(id("REPLY"), id, user.id(), content, action);
    db.change(id, action);
  }
}
