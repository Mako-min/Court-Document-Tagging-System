package court.annotation;

import com.fasterxml.jackson.databind.JsonNode;
import court.Web.User;
import court.annotation.SubmissionService.Context;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tasks/{task}/documents/{doc}/annotation-sets/{set}")
public class SubmissionController {
  private final SubmissionService submissions;
  private final SubmissionServiceImpl drafts;

  public SubmissionController(SubmissionService submissions, SubmissionServiceImpl drafts) {
    this.submissions = submissions;
    this.drafts = drafts;
  }

  @ModelAttribute("context")
  Context context(
      @RequestAttribute User user,
      @PathVariable String task,
      @PathVariable String doc,
      @PathVariable String set) {
    return new Context(user.id(), task, doc, set);
  }

  @GetMapping({"", "/draft"})
  Object workspace(@ModelAttribute("context") Context c) {
    return drafts.workspace(c);
  }

  @PutMapping("/draft")
  Object save(@ModelAttribute("context") Context c, @RequestBody JsonNode cmd) {
    return drafts.save(c, cmd);
  }

  @PostMapping("/graphs")
  Object graph(@ModelAttribute("context") Context c, @RequestBody JsonNode cmd) {
    return drafts.generate(c, cmd);
  }

  @PostMapping("/submissions")
  ResponseEntity<?> submit(@ModelAttribute("context") Context c, @RequestBody JsonNode cmd) {
    var result = submissions.submit(c, cmd);
    return ResponseEntity.status(result.created() ? 201 : 200).body(result.receipt());
  }

  @GetMapping("/submissions/by-request/{request}")
  Object get(@ModelAttribute("context") Context c, @PathVariable String request) {
    return submissions.getReceipt(c, request);
  }
}
