package court.review;

import com.fasterxml.jackson.databind.JsonNode;
import court.Web.User;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ReviewController {
  private static final String DOC = "/tasks/{task}/documents/{doc}";
  private final ReviewService service;

  public ReviewController(ReviewService service) {
    this.service = service;
  }

  @GetMapping(DOC + "/review")
  Object view(@RequestAttribute User user, @PathVariable String task, @PathVariable String doc) {
    return service.view(user, task, doc);
  }

  @PostMapping(DOC + "/comparisons")
  Object compare(@RequestAttribute User user, @PathVariable String task, @PathVariable String doc) {
    return service.compare(user, task, doc);
  }

  @PostMapping(DOC + "/decisions")
  Object decide(
      @RequestAttribute User user,
      @PathVariable String task,
      @PathVariable String doc,
      @RequestBody JsonNode cmd) {
    return response(service.decide(user, task, doc, cmd, false));
  }

  @PostMapping(DOC + "/relation-decisions")
  Object relations(
      @RequestAttribute User user,
      @PathVariable String task,
      @PathVariable String doc,
      @RequestBody JsonNode cmd) {
    return response(service.decide(user, task, doc, cmd, true));
  }

  private ResponseEntity<?> response(ReviewService.Response result) {
    return ResponseEntity.status(result.created() ? 201 : 200).body(result.body());
  }

  @PostMapping(DOC + "/review-graph")
  Object graph(@RequestAttribute User user, @PathVariable String task, @PathVariable String doc) {
    return service.graph(user, task, doc);
  }

  @PostMapping(DOC + "/finalize")
  Object finish(
      @RequestAttribute User user,
      @PathVariable String task,
      @PathVariable String doc,
      @RequestBody JsonNode cmd) {
    return service.finish(user, task, doc, cmd);
  }

  @PostMapping(DOC + "/notes")
  Object note(
      @RequestAttribute User user,
      @PathVariable String task,
      @PathVariable String doc,
      @RequestBody JsonNode cmd) {
    return service.note(user, task, doc, cmd);
  }

  @GetMapping("/expert")
  Object expert(@RequestAttribute User user) {
    return service.expert(user);
  }

  @PostMapping("/notes/{id}/replies")
  void reply(@RequestAttribute User user, @PathVariable String id, @RequestBody JsonNode cmd) {
    service.reply(user, id, cmd);
  }
}
