package court.task;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import court.*;
import court.Web.User;
import court.annotation.SubmissionPolicy;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class TaskService {
  final TaskMapper db;
  final AccountMapper accounts;
  final Path files;

  public byte[] original(String id) throws IOException {
    var file = db.fileById(id);
    if (file == null) throw missing();
    if ("SAMPLE".equals(id)) return file.s("body").getBytes(StandardCharsets.UTF_8);
    return Files.readAllBytes(files.resolve(file.s("file_key")));
  }

  public TaskService(TaskMapper db, AccountMapper accounts, @Value("${app.files}") String files) {
    this.db = db;
    this.accounts = accounts;
    this.files = Path.of(files);
  }

  String extract(String name, byte[] bytes) {
    String lower = name.toLowerCase(Locale.ROOT);
    try {
      if (lower.endsWith(".txt"))
        return StandardCharsets.UTF_8
            .newDecoder()
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
            .replaceFirst("^\uFEFF", "");
      if (lower.endsWith(".docx"))
        try (var doc = new XWPFDocument(new ByteArrayInputStream(bytes));
            var text = new XWPFWordExtractor(doc)) {
          return text.getText();
        }
      if (lower.endsWith(".pdf"))
        try (var pdf = Loader.loadPDF(bytes)) {
          require(!pdf.isEncrypted(), "请提供未加密的 PDF");
          return new PDFTextStripper().getText(pdf);
        }
    } catch (Problem e) {
      throw e;
    } catch (Exception e) {
      throw new Problem(422, "INVALID_FILE", "文件损坏、加密或编码错误，请提供可读取的文档");
    }
    throw invalid("仅接受 UTF-8 TXT、DOCX 和文字 PDF");
  }

  static void checkText(String body) {
    require(
        !body.isBlank() && length(body) <= 100000,
        "正文为空或超过 100000 码点，实际 " + length(body) + "。扫描件请先转为文字");
  }

  static Row candidate(Row row) {
    String text = row.s("body");
    int a = text.indexOf("本院认为");
    int b = a < 0 ? -1 : text.indexOf("判决如下", a);
    if (a >= 0) {
      row.put("start", text.codePointCount(0, a));
      row.put("end", b < 0 ? length(text) : text.codePointCount(0, b));
      row.put("candidate", text.substring(a, b < 0 ? text.length() : b));
    }
    return row;
  }

  @Transactional(rollbackFor = Exception.class)
  public Object upload(User user, MultipartFile file, boolean force) throws IOException {
    user.check("ADMIN");
    String name = Objects.requireNonNullElse(file.getOriginalFilename(), "");
    byte[] bytes = file.getBytes();
    String hash = hash(bytes);
    var same = db.duplicates(hash);
    if (!force && !same.isEmpty()) return obj("duplicates", same);
    String body = extract(name, bytes);
    checkText(body);
    String id = id("FILE");
    Files.createDirectories(files);
    Files.write(files.resolve(id), bytes, StandardOpenOption.CREATE_NEW);
    db.file(id, name, hash, body, user.id());
    accounts.audit(user.id(), "IMPORT_FILE", id, "OK");
    return candidate(db.fileById(id));
  }

  @Transactional
  public Object create(User user, JsonNode cmd) {
    user.check("ADMIN");
    String guide = key(cmd, "guide_version_id");
    var g = db.guide(guide);
    require(g != null && g.s("status").equals("PUBLISHED"), "请选择已发布指南");
    String task = id("T");
    var docs = list(cmd, "documents");
    require(!docs.isEmpty(), "请选择文书");
    db.task(task, str(cmd, "title"), guide, user.id());
    var assigned = arr();
    var seen = new HashSet<String>();
    for (var item : docs) {
      var text = db.textById(key(item, "text_id"));
      require(
          text != null && text.get("confirmed_by") != null && seen.add(text.s("document_id")),
          "文书重复或裁判理由尚未确认");
      var people = new LinkedHashSet<String>();
      for (var n : list(item, "annotators")) people.add(n.asText());
      require(people.size() >= 2, text.s("document_id") + " 至少分配两名不同标注员");
      String td = id("TD"), reviewer = key(item, "reviewer");
      db.bind(td, task, text.s("document_id"), text.s("text_id"));
      assign(td, reviewer, "REVIEWER");
      for (String uid : people) {
        assign(td, uid, "ANNOTATOR");
        db.personal(id("SET"), td, uid);
      }
      assigned.add(
          obj("document_id", text.s("document_id"), "annotators", people, "reviewer", reviewer));
    }
    accounts.audit(user.id(), "CREATE_TASK", task, "OK");
    return obj("task_id", task, "documents", assigned);
  }

  void assign(String td, String uid, String role) {
    Row u = accounts.user(uid);
    require(u != null && role.equals(u.s("role")), "分配人员角色不符：" + uid);
    db.assign(td, uid, role);
  }

  @Transactional
  public Object document(User user, JsonNode cmd) {
    user.check("ADMIN");
    var file = db.fileById(key(cmd, "file_key"));
    require(file != null, "请先上传文件");
    String doc = id("D"), src = id("SRC");
    db.document(
        doc, str(cmd, "case_no"), str(cmd, "title"), metadata(cmd), file.s("file_key"), user.id());
    db.text(src, doc, null, file.s("body"), null);
    accounts.audit(user.id(), "DOCUMENT", doc, "OK");
    return candidate(db.textById(src));
  }

  String metadata(JsonNode cmd) {
    var data = cmd.path("metadata");
    str(data, "court");
    str(data, "category");
    return data.toString();
  }

  @Transactional
  public Object confirm(User user, String doc, JsonNode cmd) {
    user.check("ADMIN");
    var src = db.textById(key(cmd, "source_id"));
    require(
        src != null && src.get("source_id") == null && doc.equals(src.s("document_id")), "原始文书不匹配");
    int a = number(cmd, "start"), b = number(cmd, "end");
    slice(src.s("body"), a, b);
    String body = str(cmd, "body"), id = id("TXT");
    checkText(body);
    db.text(id, doc, src.s("text_id"), body, user.id());
    db.correction(id, src.s("text_id"), a, b, candidate(src).s("candidate"), length(body));
    accounts.audit(user.id(), "CONFIRM_TEXT", id, "OK");
    return db.textById(id);
  }

  @Transactional
  public Object guide(User user, JsonNode cmd) {
    user.check("ADMIN");
    String id = id("G"), file = key(cmd, "file_key");
    require(db.fileById(file) != null, "未找到指南原件");
    var previous = cmd.hasNonNull("previous") ? db.guide(key(cmd, "previous")) : null;
    db.addGuide(
        id,
        previous == null ? id : previous.s("guide_id"),
        previous == null ? 1 : previous.i("revision") + 1,
        str(cmd, "title"),
        cmd.path("definitions").toString(),
        file,
        user.id());
    return db.guide(id).unpack("definitions");
  }

  @Transactional
  public Object publish(User user, String id, JsonNode cmd) {
    user.check("ADMIN");
    var defs = cmd.path("definitions");
    SubmissionPolicy.guide(defs, true);
    revision(db.publish(id, defs.toString()) == 1);
    accounts.audit(user.id(), "PUBLISH_GUIDE", id, "OK");
    return db.guide(id).unpack("definitions");
  }
}
