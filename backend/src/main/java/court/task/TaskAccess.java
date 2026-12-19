package court.task;

import court.Common.Row;
import org.apache.ibatis.annotations.*;

@Mapper
public interface TaskAccess {
  String SCOPE =
      """
SELECT d.*,t.title task_title,t.guide_version_id,g.definitions,g.title guide_title,x.body,
 m.role member_role, a.confirmed_at, s.set_id,s.reviewed_id
FROM task_document d JOIN task t USING(task_id)
JOIN guide_version g ON g.version_id=t.guide_version_id
JOIN text_version x ON x.text_id=d.text_id
JOIN doc_member m ON m.td_id=d.td_id AND m.user_id=#{uid} AND m.active
LEFT JOIN guide_ack a ON a.task_id=d.task_id AND a.user_id=m.user_id AND a.guide_version_id=t.guide_version_id
LEFT JOIN annotation_set s ON s.td_id=d.td_id AND s.owner_id=m.user_id
WHERE d.task_id=#{task} AND d.document_id=#{doc}
""";

  @Select(SCOPE + " AND m.role='ANNOTATOR' AND s.set_id=#{set} FOR SHARE OF d,m")
  Row canSubmit(String uid, String task, String doc, String set);

  @Select(SCOPE + " AND m.role='REVIEWER' FOR UPDATE OF d")
  Row review(String uid, String task, String doc);

  @Select(SCOPE)
  Row member(String uid, String task, String doc);
}
