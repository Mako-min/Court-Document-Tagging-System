package court.review;

import court.Common.Row;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ReviewMapper {
  @Select(
      """
SELECT s.submission_id,s.submitted_by,s.set_id,s.version_id,s.reviewed_element_version_id,s.graph_id,v.snapshot
FROM stage_submission s JOIN annotation_set a USING(set_id)
JOIN doc_member m ON m.td_id=a.td_id AND m.user_id=a.owner_id AND m.active
JOIN work_version v ON v.version_id=s.version_id
WHERE a.td_id=#{td} AND s.stage=#{stage}
AND s.source_revision=(SELECT MAX(s2.source_revision) FROM stage_submission s2 WHERE s2.set_id=s.set_id AND s2.stage=s.stage)
ORDER BY s.submitted_by
""")
  List<Row> inputs(String td, String stage);

  @Select(
      "SELECT user_id FROM doc_member WHERE td_id=#{td} AND role='ANNOTATOR' AND active ORDER BY"
          + " user_id")
  List<String> assigned(String td);

  @Insert(
      "INSERT INTO comparison(cmp_id,td_id,stage,revision,report)"
          + " VALUES(#{id},#{d.td_id},#{d.stage},#{d.revision},#{report})")
  void comparison(String id, Row d, String report);

  @Insert("INSERT INTO comparison_input VALUES(#{cmp},#{s.submission_id},#{s.submitted_by})")
  void input(String cmp, Row s);

  @Select("SELECT * FROM comparison WHERE td_id=#{td} AND cmp_id=#{cmp}")
  Row comparisonById(String td, String cmp);

  @Select("SELECT * FROM comparison WHERE td_id=#{td} ORDER BY created_at DESC LIMIT 1")
  Row lastComparison(String td);

  @Select("SELECT * FROM decision WHERE td_id=#{td} AND actor_id=#{uid} AND request_id=#{req}")
  Row old(String td, String uid, String req);

  @Insert(
      """
INSERT INTO decision(decision_id,cmp_id,td_id,actor_id,request_id,request_hash,result_id,details,receipt)
VALUES(#{id},#{cmp},#{td},#{uid},#{req},#{hash},#{result},#{details},#{receipt})
""")
  void decide(
      String id,
      String cmp,
      String td,
      String uid,
      String req,
      String hash,
      String result,
      String details,
      String receipt);

  @Update("UPDATE annotation_set SET reviewed_id=#{id} WHERE set_id=#{set}")
  void reviewed(String set, String id);

  @Update(
      """
UPDATE task_document SET stage=#{stage},revision=revision+1,cut_id=COALESCE(#{cut},cut_id),decision_version=#{decision} WHERE td_id=#{td}
""")
  void advance(String td, String stage, String cut, String decision);

  @Insert(
      "INSERT INTO final_result(final_id,td_id,relation_id,graph_id,confirmed_by)"
          + " VALUES(#{id},#{d.td_id},#{d.decision_version},#{graph},#{uid})")
  void finish(String id, Row d, String graph, String uid);

  @Select("SELECT * FROM review_note WHERE td_id=#{td} ORDER BY created_at")
  List<Row> notes(String td);

  @Select("SELECT * FROM note_reply WHERE note_id=#{id} ORDER BY created_at")
  List<Row> replies(String id);

  @Select("SELECT * FROM review_note WHERE expert_id=#{uid}")
  List<Row> expert(String uid);

  @Select("SELECT * FROM review_note WHERE note_id=#{id} FOR UPDATE")
  Row note(String id);

  @Insert(
      "INSERT INTO review_note(note_id,td_id,cmp_id,author,expert_id,status,content)"
          + " VALUES(#{id},#{td},#{cmp},#{uid},#{expert},#{status},#{content})")
  void noteAdd(
      String id, String td, String cmp, String uid, String expert, String status, String content);

  @Insert(
      "INSERT INTO note_reply(reply_id,note_id,author,content,action)"
          + " VALUES(#{id},#{note},#{uid},#{content},#{action})")
  void respond(String id, String note, String uid, String content, String action);

  @Update("UPDATE review_note SET status=#{status} WHERE note_id=#{id}")
  void change(String id, String status);

  @Select("SELECT * FROM decision WHERE td_id=#{td} ORDER BY decided_at DESC")
  List<Row> decisions(String td);

  @Select("SELECT * FROM comparison WHERE td_id=#{td} ORDER BY created_at DESC")
  List<Row> comparisons(String td);
}
