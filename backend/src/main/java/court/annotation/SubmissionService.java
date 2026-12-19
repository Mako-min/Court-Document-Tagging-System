package court.annotation;

import com.fasterxml.jackson.databind.JsonNode;
import court.Common.Row;

public interface SubmissionService {
  record Context(String uid, String task, String doc, String set) {}

  record Result(boolean created, Row receipt) {}

  Result submit(Context ctx, JsonNode cmd);

  Row getReceipt(Context ctx, String request);
}
