package court;

import static court.Common.*;
import static org.junit.jupiter.api.Assertions.*;

import court.annotation.SubmissionPolicy;
import court.review.Comparison;
import java.util.List;
import org.junit.jupiter.api.Test;

class PolicyTest {
  private Row row(String name, String snapshot) {
    Row r = new Row();
    r.put("submitted_by", name);
    r.put("snapshot", snapshot);
    r.put("submission_id", "S-" + name);
    return r;
  }

  @Test
  void scoreUsesLowestPairWithoutRounding() {
    var a = row("A", "{\"boundaries\":[1,2,3,4,5]}");
    var b = row("B", "{\"boundaries\":[1,2,3,4]}");
    var c = row("C", "{\"boundaries\":[]}");
    assertEquals(0.8, Comparison.compare(List.of(a, b, a), "CUT").get("minimum").asDouble());
    assertEquals(0, Comparison.compare(List.of(a, b, c), "CUT").get("minimum").asDouble());
    assertEquals(1, Comparison.compare(List.of(c, c), "CUT").get("minimum").asDouble());
  }

  @Test
  void hashPreservesArraysWhitespaceAndNull() {
    assertEquals(
        digest(obj("a", 1, "b", obj("x", 3, "y", 2))),
        digest(obj("b", obj("y", 2, "x", 3), "a", 1)));
    assertNotEquals(digest(obj("a", List.of(1, 2))), digest(obj("a", List.of(2, 1))));
    assertNotEquals(digest(obj("a", " x")), digest(obj("a", "x")));
    assertNotEquals(digest(obj("a", null)), digest(obj()));
    assertEquals("𠮷", slice("a𠮷b", 1, 2));
  }

  @Test
  void graphSourceAndOptionalFormatRule() {
    var defs =
        parse(
            """
{"categories":{"命题":["事实"]},"relation_types":{"支持":{"arity":2,"direction":"source_to_target","objects":[
{"role":"source","object_type":"either"},{"role":"target","object_type":"element"}]}}}
""");
    var data =
        parse(
            """
{"elements":[{"id":"P1","start":0,"end":1,"type":"事实","category":"命题","text":"甲"},
             {"id":"P2","start":1,"end":2,"type":"事实","category":"命题","text":"乙"}],
 "relations":[{"id":"R1","type":"支持","direction":"source_to_target","objects":[
  {"object_type":"element","object_id":"P1","role":"source"},{"object_type":"element","object_id":"P2","role":"target"}]}]}
""");
    var d = new Row();
    d.put("td_id", "TD");
    d.put("stage", "RELATION");
    d.put("body", "甲乙");
    d.put("definitions", defs.toString());
    d.put("reviewed_id", "EL");
    d.put("confirmed_at", "ok");
    d.put("set_id", "SET");
    d.put("cut_id", "CUT");
    d.put("text_id", "TXT");
    d.put("guide_version_id", "G");
    var v = new Row();
    v.putAll(d);
    v.put("element_id", "EL");
    v.put("snapshot", data.toString());
    v.put("kind", "RELATION");
    v.put("version_id", "REL");
    var graph = new Row();
    graph.put("relation_version_id", "REL");
    graph.put("graph_id", "GRAPH");
    graph.put("format_ok", false);
    var draft = new Row();
    draft.put("revision", 7);
    var cmd =
        obj(
            "stage",
            "RELATION",
            "expected_revision",
            7,
            "offset_unit",
            "unicode_code_point",
            "text_version_id",
            "TXT",
            "guide_version_id",
            "G",
            "segmentation_version_id",
            "CUT",
            "relation_version_id",
            "REL",
            "reviewed_element_version_id",
            "EL",
            "graph_version_id",
            "GRAPH",
            "elements",
            data.get("elements"),
            "relations",
            data.get("relations"));
    var policy = new SubmissionPolicy(false);
    policy.check(d, draft, v, graph, cmd);
    assertEquals(
        "GRAPH_MISMATCH",
        assertThrows(Problem.class, () -> new SubmissionPolicy(true).check(d, draft, v, graph, cmd))
            .code);
    graph.put("relation_version_id", "OTHER");
    assertEquals(
        "GRAPH_MISMATCH",
        assertThrows(Problem.class, () -> policy.check(d, draft, v, graph, cmd)).code);
    d.remove("reviewed_id");
    assertEquals(
        "STAGE_NOT_READY",
        assertThrows(Problem.class, () -> policy.check(d, draft, v, graph, cmd)).code);
  }
}
