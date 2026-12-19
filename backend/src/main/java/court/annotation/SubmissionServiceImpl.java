package court.annotation;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import court.AccountMapper;
import court.task.TaskAccess;
import java.util.*;
import org.springframework.dao.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SubmissionServiceImpl implements SubmissionService {
  private final TaskAccess access;
  private final AnnotationSetMapper sets;
  private final SubmissionMapper submissions;
  private final VersionMapper versions;
  private final Versions store;
  private final SubmissionPolicy policy;
  private final AccountMapper audit;
  private final TransactionTemplate tx;

  public SubmissionServiceImpl(
      TaskAccess access,
      AnnotationSetMapper sets,
      SubmissionMapper submissions,
      VersionMapper versions,
      Versions store,
      SubmissionPolicy policy,
      AccountMapper audit,
      PlatformTransactionManager manager) {
    this.access = access;
    this.sets = sets;
    this.submissions = submissions;
    this.versions = versions;
    this.store = store;
    this.policy = policy;
    this.audit = audit;
    tx = new TransactionTemplate(manager);
    tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
  }

  private Row owned(Context c, boolean lock) {
    Row d =
        lock
            ? access.canSubmit(c.uid(), c.task(), c.doc(), c.set())
            : access.member(c.uid(), c.task(), c.doc());
    allow(d != null && "ANNOTATOR".equals(d.s("member_role")) && c.set().equals(d.s("set_id")));
    if (lock) allow(sets.lockOwned(d.s("td_id"), c.uid(), c.set()) != null);
    return d;
  }

  private Row receipt(Row row) {
    if (row == null) throw missing();
    row.remove("request_hash");
    return row;
  }

  public Row getReceipt(Context c, String request) {
    owned(c, false);
    return receipt(submissions.findByRequest(c.set(), request));
  }

  @Transactional(readOnly = true)
  public Object workspace(Context c) {
    var d = owned(c, false);
    stage(d.get("confirmed_at") != null);
    var draft = sets.draft(c.set(), d.s("stage"));
    var history = submissions.history(c.set());
    history.forEach(
        r -> {
          receipt(r);
          r.put("snapshot", store.data(r.s("version_id")));
        });
    var graph = draft == null ? null : store.graph(draft.s("graph_id"));
    return obj(
        "document",
        d.unpack("definitions"),
        "draft",
        draft,
        "history",
        history,
        "snapshot",
        draft == null ? null : store.data(draft.s("version_id")),
        "graph",
        graph == null ? null : graph.json("graph_data"),
        "cut",
        d.get("cut_id") == null ? null : store.data(d.s("cut_id")),
        "reviewed",
        d.get("reviewed_id") == null ? null : store.data(d.s("reviewed_id")));
  }

  @Transactional
  public Object save(Context c, JsonNode cmd) {
    var d = owned(c, true);
    String stage = str(cmd, "stage");
    stage(
        d.get("confirmed_at") != null
            && stage.equals(d.s("stage"))
            && Set.of("CUT", "ELEMENT", "RELATION").contains(stage)
            && (stage.equals("CUT") || d.get("cut_id") != null)
            && (!stage.equals("RELATION") || d.get("reviewed_id") != null));
    var old = sets.lockDraft(c.set(), stage);
    int rev = number(cmd, "expected_revision");
    revision(rev == (old == null ? 0 : old.i("revision")));
    SubmissionPolicy.bindings(d, cmd);
    ObjectNode data;
    var issues = arr();
    String element = null;
    if (stage.equals("CUT")) {
      data = obj("boundaries", list(cmd, "boundaries"));
      SubmissionPolicy.cuts(d.s("body"), data);
    } else {
      boolean rel = stage.equals("RELATION");
      if (rel) {
        element = d.s("reviewed_id");
        var reviewed = versions.version(element);
        require(
            c.set().equals(reviewed.s("set_id")) && "REVIEWED".equals(reviewed.s("kind")),
            "复核要素归属无效");
        data =
            obj(
                "elements",
                reviewed.json("snapshot").get("elements"),
                "relations",
                list(cmd, "relations"));
      } else data = obj("elements", list(cmd, "elements"));
      SubmissionPolicy.validate(d.s("body"), d.json("definitions"), data, false, rel);
      if (data.path(rel ? "relations" : "elements").isEmpty())
        issues.add("尚未添加" + (rel ? "关系" : "要素"));
    }
    String version = store.save(d, c.set(), stage, element, data);
    revision(
        (old == null
                ? sets.create(c.set(), stage, version)
                : sets.update(c.set(), stage, version, rev))
            == 1);
    var saved = sets.draft(c.set(), stage);
    saved.put("validation_issues", issues);
    return saved;
  }

  @Transactional
  public Object generate(Context c, JsonNode cmd) {
    var d = owned(c, true);
    stage("RELATION".equals(d.s("stage")) && d.get("confirmed_at") != null);
    var draft = sets.lockDraft(c.set(), "RELATION");
    stage(draft != null);
    revision(
        number(cmd, "expected_revision") == draft.i("revision")
            && draft.s("version_id").equals(key(cmd, "relation_version_id")));
    var version = draft.s("version_id");
    SubmissionPolicy.validate(d.s("body"), d.json("definitions"), store.data(version), true, true);
    var result = store.generate(version);
    revision(sets.attach(c.set(), version, str(result, "graph_version_id")) == 1);
    return result;
  }

  public Result submit(Context c, JsonNode cmd) {
    try {
      return tx.execute(status -> write(c, cmd, false));
    } catch (DuplicateKeyException conflict) {
      return tx.execute(status -> write(c, cmd, true));
    }
  }

  private Result write(Context c, JsonNode cmd, boolean recover) {
    Row d = owned(c, true);
    String request = key(cmd, "request_id"), stage = str(cmd, "stage");
    Row draft = sets.lockDraft(c.set(), stage);
    String digest = digest(cmd);
    var old = submissions.findByRequest(c.set(), request);
    if (old != null) {
      if (!digest.equals(old.s("request_hash")))
        throw new Problem(409, "REQUEST_CONFLICT", "请求号已用于不同内容，请核对原回执");
      return new Result(false, receipt(old));
    }
    int rev = number(cmd, "expected_revision");
    if (!Set.of("CUT", "ELEMENT", "RELATION").contains(stage)) throw invalid("stage");
    if (draft != null) revision(rev == draft.i("revision"));
    if (submissions.submitted(c.set(), stage, rev) > 0)
      throw new Problem(409, "REVISION_SUBMITTED", "此修订已提交，请查看历史回执");
    if (recover) throw new Problem(500, "SAVE_FAILED", "写入失败，请稍后查询");
    Row version = draft == null ? null : versions.version(draft.s("version_id"));
    policy.check(d, draft, version, draft == null ? null : store.graph(draft.s("graph_id")), cmd);
    if (stage.equals("RELATION")) {
      Row reviewed = versions.version(d.s("reviewed_id"));
      require(
          reviewed != null
              && "REVIEWED".equals(reviewed.s("kind"))
              && c.set().equals(reviewed.s("set_id"))
              && d.s("cut_id").equals(reviewed.s("cut_id"))
              && d.s("text_id").equals(reviewed.s("text_id"))
              && d.s("guide_version_id").equals(reviewed.s("guide_version_id"))
              && reviewed.json("snapshot").path("elements").equals(cmd.get("elements")),
          "复核来源与要素快照不一致");
    }
    String id = id("SUB");
    boolean rel = stage.equals("RELATION");
    if (submissions.insert(
            id,
            draft,
            request,
            digest,
            c.uid(),
            rel ? d.s("reviewed_id") : null,
            rel ? draft.s("version_id") : null)
        != 1) throw new Problem(500, "SAVE_FAILED", "提交写入失败");
    audit.audit(c.uid(), "SUBMIT_" + stage, id, "OK");
    return new Result(true, receipt(submissions.findByRequest(c.set(), request)));
  }
}
