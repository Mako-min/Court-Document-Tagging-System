package court.annotation;

import court.Common.Row;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface SubmissionMapper {
  String BASE =
      """
SELECT s.submission_id,d.task_id,d.document_id,s.set_id annotation_set_id,s.submitted_by,s.stage,s.status,s.source_revision,
CONCAT(DATE_FORMAT(s.submitted_at,'%Y-%m-%dT%H:%i:%s.'),LEFT(DATE_FORMAT(s.submitted_at,'%f'),3),'Z') submitted_at,
v.guide_version_id,v.text_id text_version_id,v.cut_id segmentation_version_id,s.reviewed_element_version_id,
s.relation_version_id,s.graph_id graph_version_id,s.request_id,s.request_hash,s.version_id
FROM stage_submission s JOIN work_version v ON v.version_id=s.version_id JOIN task_document d ON d.td_id=v.td_id
""";

  @Select(BASE + " WHERE s.set_id=#{set} AND s.request_id=#{request}")
  Row findByRequest(String set, String request);

  @Select(BASE + " WHERE s.set_id=#{set} ORDER BY s.submitted_at DESC,s.source_revision DESC")
  List<Row> history(String set);

  @Select(
      "SELECT COUNT(*) FROM stage_submission WHERE set_id=#{set} AND stage=#{stage} AND"
          + " source_revision=#{rev}")
  int submitted(String set, String stage, int rev);

  @Insert(
      """
INSERT INTO stage_submission(submission_id,set_id,stage,source_revision,request_id,request_hash,submitted_by,submitted_at,version_id,reviewed_element_version_id,relation_version_id,graph_id)
VALUES(#{id},#{draft.set_id},#{draft.stage},#{draft.revision},#{request},#{digest},#{uid},UTC_TIMESTAMP(3),#{draft.version_id},#{element},#{relation},#{draft.graph_id})
""")
  int insert(
      String id,
      Row draft,
      String request,
      String digest,
      String uid,
      String element,
      String relation);
}
