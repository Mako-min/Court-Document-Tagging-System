package court.learning;

import com.fasterxml.jackson.databind.JsonNode;
import court.Web.User;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class LearningController {
  private final LearningService service;

  public LearningController(LearningService service) {
    this.service = service;
  }

  @GetMapping("/results/{id}")
  Object result(@RequestAttribute User user, @PathVariable String id) {
    return service.result(user, id, null);
  }

  @PostMapping("/results/{id}/export")
  Object export(@RequestAttribute User user, @PathVariable String id, @RequestParam String format) {
    return service.result(user, id, format);
  }

  @PostMapping("/imports")
  Object add(
      @RequestAttribute User user,
      @RequestBody JsonNode cmd,
      @RequestParam(defaultValue = "false") boolean confirm) {
    return service.imported(user, cmd, confirm);
  }

  @GetMapping("/imports")
  Object imports(@RequestAttribute User user) {
    return service.imports(user);
  }

  @GetMapping("/exercises")
  Object exercises(@RequestAttribute User user) {
    return service.exercises(user);
  }

  @PostMapping("/exercises")
  Object publish(@RequestAttribute User user, @RequestBody JsonNode cmd) {
    return service.publish(user, cmd);
  }

  @PutMapping("/exercises/{id}/answer")
  Object answer(@RequestAttribute User user, @PathVariable String id, @RequestBody JsonNode cmd) {
    return service.answer(user, id, cmd);
  }

  @GetMapping("/trials")
  Object trials(@RequestAttribute User user) {
    return service.trials(user);
  }

  @PostMapping("/trials")
  Object trial(@RequestAttribute User user, @RequestBody JsonNode cmd) {
    return service.trial(user, cmd);
  }

  @PostMapping("/trials/{id}")
  void action(@RequestAttribute User user, @PathVariable String id, @RequestBody JsonNode cmd) {
    service.trialAction(user, id, cmd);
  }
}
