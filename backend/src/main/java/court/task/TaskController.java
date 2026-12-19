package court.task;

import static court.Common.*;

import com.fasterxml.jackson.databind.JsonNode;
import court.Web.User;
import java.io.IOException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class TaskController {
  private final TaskService service;
  private final TaskMapper db;

  public TaskController(TaskService service, TaskMapper db) {
    this.service = service;
    this.db = db;
  }

  @GetMapping("/tasks")
  Object tasks(@RequestAttribute User user) {
    return db.tasks(user.id());
  }

  @GetMapping("/tasks/{td}/quality")
  Object quality(@RequestAttribute User user, @PathVariable String td) {
    var r =
        db.tasks(user.id()).stream().filter(t -> td.equals(t.s("td_id"))).findFirst().orElse(null);
    allow(r != null);
    return obj(
        "feedback",
        db.feedback(td),
        "comparisons",
        user.is("ADMIN", "REVIEWER")
            ? db.quality(td).stream().map(x -> x.unpack("pairs", "minimum")).toList()
            : null);
  }

  @PostMapping("/tasks")
  Object create(@RequestAttribute User user, @RequestBody JsonNode body) {
    return service.create(user, body);
  }

  @PostMapping("/tasks/{task}/ack")
  void ack(@RequestAttribute User user, @PathVariable String task) {
    allow(
        db.tasks(user.id()).stream()
            .anyMatch(r -> task.equals(r.s("task_id")) && "ANNOTATOR".equals(r.s("member_role"))));
    db.ack(task, user.id());
  }

  @PostMapping("/files")
  Object upload(
      @RequestAttribute User user,
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "false") boolean force)
      throws IOException {
    return service.upload(user, file, force);
  }

  @GetMapping("/files/{id}")
  ResponseEntity<byte[]> file(@RequestAttribute User user, @PathVariable String id)
      throws IOException {
    user.check("ADMIN");
    var file = db.fileById(id);
    if (file == null) throw missing();
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header(
            "Content-Disposition",
            ContentDisposition.attachment()
                .filename(file.s("filename"), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(service.original(id));
  }

  @GetMapping("/documents")
  Object docs(@RequestAttribute User user) {
    user.check("ADMIN");
    return db.documents().stream().map(d -> d.unpack("case_metadata")).toList();
  }

  @GetMapping("/texts/{id}")
  Object text(@RequestAttribute User user, @PathVariable String id) {
    user.check("ADMIN");
    var r = db.textById(id);
    if (r == null) throw missing();
    return TaskService.candidate(r);
  }

  @PostMapping("/documents")
  Object doc(@RequestAttribute User user, @RequestBody JsonNode cmd) {
    return service.document(user, cmd);
  }

  @PutMapping("/documents/{id}")
  void update(@RequestAttribute User user, @PathVariable String id, @RequestBody JsonNode cmd) {
    user.check("ADMIN");
    require(
        db.update(id, str(cmd, "title"), str(cmd, "case_no"), service.metadata(cmd)) == 1, "文书不存在");
  }

  @PostMapping("/documents/{id}/confirm")
  Object confirm(@RequestAttribute User user, @PathVariable String id, @RequestBody JsonNode cmd) {
    return service.confirm(user, id, cmd);
  }

  @GetMapping("/guides")
  Object guides(@RequestAttribute User user) {
    user.check("ADMIN");
    return db.guides().stream().map(g -> g.unpack("definitions")).toList();
  }

  @GetMapping("/guides/{id}")
  Object guide(@RequestAttribute User user, @PathVariable String id) {
    allow(user.is("ADMIN") || db.authorized(user.id(), id) > 0);
    var g = db.guide(id);
    if (g == null) throw missing();
    if (g.get("file_key") != null) g.put("body", db.fileById(g.s("file_key")).s("body"));
    return g.unpack("definitions");
  }

  @PostMapping("/guides")
  Object add(@RequestAttribute User user, @RequestBody JsonNode cmd) {
    return service.guide(user, cmd);
  }

  @PostMapping("/guides/{id}/publish")
  Object publish(@RequestAttribute User user, @PathVariable String id, @RequestBody JsonNode cmd) {
    return service.publish(user, id, cmd);
  }
}
