package court.annotation;

import static court.Common.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Versions {
  private final VersionMapper db;

  public Versions(VersionMapper db) {
    this.db = db;
  }

  public JsonNode data(String id) {
    return db.version(id).json("snapshot");
  }

  public String save(
      Row doc, String owner, String kind, String element, JsonNode data, String... sources) {
    String id = id(kind);
    db.add(id, doc, owner, kind, element, data.toString());
    for (var source : sources) db.source(id, source);
    if (data.has("elements") && element == null) db.elements(id);
    if (data.has("relations")) {
      db.relations(id);
      db.objects(id);
    }
    return id;
  }

  public static ObjectNode graph(JsonNode data) {
    var roles = new LinkedHashMap<String, Set<String>>();
    for (var r : data.path("relations"))
      for (var o : r.path("objects"))
        roles
            .computeIfAbsent(o.path("object_id").asText(), k -> new LinkedHashSet<>())
            .add("source".equals(o.path("role").asText()) ? "前提" : "结论");
    return obj("nodes", data.path("elements"), "edges", data.path("relations"), "roles", roles);
  }

  public ObjectNode generate(String version) {
    var graph = graph(data(version));
    String id = id("GRAPH");
    db.addGraph(id, version, graph.toString());
    return obj("graph_version_id", id, "relation_version_id", version, "graph", graph);
  }

  public Row graph(String id) {
    return id == null ? null : db.graph(id);
  }
}
