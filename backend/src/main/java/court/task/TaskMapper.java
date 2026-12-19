package court.task;

import court.Common.Row;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface TaskMapper {
  @Select(
      """
      SELECT c.stage,c.created_at,c.rules,c.cmp_id,JSON_EXTRACT(c.report,'$.pairs') pairs,
      JSON_EXTRACT(c.report,'$.minimum') minimum,JSON_LENGTH(c.report,'$.differences') items,
      JSON_LENGTH(c.report,'$.source_submission_ids') participants
      FROM comparison c WHERE c.td_id=#{td} ORDER BY c.created_at DESC
      """)
  List<Row> quality(String td);

  @Select(
      """
      SELECT n.content,n.created_at,n.author,n.cmp_id FROM review_note n
      WHERE n.td_id=#{td} AND n.expert_id IS NULL ORDER BY n.created_at DESC
      """)
  List<Row> feedback(String td);

  @Select("SELECT filename,file_key FROM material WHERE file_hash=#{hash}")
  List<Row> duplicates(String hash);

  @Insert(
      "INSERT INTO material(file_key,filename,file_hash,body,owner_id)"
          + " VALUES(#{id},#{name},#{hash},#{body},#{uid})")
  void file(String id, String name, String hash, String body, String uid);

  @Select("SELECT * FROM material WHERE file_key=#{id}")
  Row fileById(String id);

  @Select("SELECT * FROM guide_version ORDER BY created_at DESC")
  List<Row> guides();

  @Select("SELECT * FROM guide_version WHERE version_id=#{id}")
  Row guide(String id);

  @Insert(
      "INSERT INTO"
          + " guide_version(version_id,guide_id,revision,title,definitions,file_key,status,created_by)"
          + " VALUES(#{id},#{guide},#{rev},#{title},#{defs},#{file},'DRAFT',#{uid})")
  void addGuide(
      String id, String guide, int rev, String title, String defs, String file, String uid);

  @Update(
      "UPDATE guide_version SET definitions=#{defs},status='PUBLISHED' WHERE version_id=#{id} AND"
          + " status='DRAFT'")
  int publish(String id, String defs);

  @Insert("INSERT INTO document VALUES(#{id},#{no},#{title},#{metadata},#{file},#{uid})")
  void document(String id, String no, String title, String metadata, String file, String uid);

  @Update(
      "UPDATE document SET title=#{title},case_no=#{no},case_metadata=#{metadata} WHERE"
          + " document_id=#{id}")
  int update(String id, String title, String no, String metadata);

  @Insert(
      "INSERT INTO text_version(text_id,document_id,source_id,body,confirmed_by)"
          + " VALUES(#{id},#{doc},#{source},#{body},#{uid})")
  void text(String id, String doc, String source, String body, String uid);

  @Insert("INSERT INTO text_correction VALUES(#{id},#{src},#{a},#{b},#{candidate},#{end})")
  void correction(String id, String src, int a, int b, String candidate, int end);

  @Select("SELECT * FROM text_version WHERE text_id=#{id}")
  Row textById(String id);

  @Select(
      "SELECT d.*,x.text_id,x.source_id,x.created_at FROM document d JOIN text_version x"
          + " USING(document_id) ORDER BY x.created_at DESC")
  List<Row> documents();

  @Insert(
      "INSERT INTO task(task_id,title,guide_version_id,creator_id)"
          + " VALUES(#{id},#{title},#{guide},#{uid})")
  void task(String id, String title, String guide, String uid);

  @Insert(
      "INSERT INTO task_document(td_id,task_id,document_id,text_id)"
          + " VALUES(#{td},#{task},#{doc},#{text})")
  void bind(String td, String task, String doc, String text);

  @Insert("INSERT INTO doc_member(td_id,user_id,role) VALUES(#{td},#{uid},#{role})")
  void assign(String td, String uid, String role);

  @Insert("INSERT INTO annotation_set(set_id,td_id,owner_id) VALUES(#{set},#{td},#{uid})")
  void personal(String set, String td, String uid);

  @Insert(
      """
INSERT INTO guide_ack(task_id,user_id,guide_version_id)
SELECT DISTINCT t.task_id,m.user_id,t.guide_version_id FROM task t JOIN task_document d USING(task_id)
JOIN doc_member m USING(td_id) WHERE m.user_id=#{uid} AND m.active AND m.role='ANNOTATOR' AND t.task_id=#{task}
ON DUPLICATE KEY UPDATE confirmed_at=guide_ack.confirmed_at
""")
  void ack(String task, String uid);

  @Select(
      """
SELECT d.*,t.title task_title,t.guide_version_id,g.title guide_title,x.title,x.case_no,
s.set_id,a.confirmed_at,m.role member_role,f.final_id,
(SELECT COUNT(*) FROM doc_member mm WHERE mm.td_id=d.td_id AND mm.role='ANNOTATOR' AND mm.active) assigned,
(SELECT COUNT(DISTINCT ss.submitted_by) FROM stage_submission ss JOIN annotation_set aa ON aa.set_id=ss.set_id
 WHERE aa.td_id=d.td_id AND ss.stage=d.stage) submitted,
(SELECT COUNT(*) FROM stage_submission ss WHERE ss.set_id=s.set_id AND ss.stage=d.stage) mine,
NOT EXISTS(SELECT 1 FROM task_document other WHERE other.task_id=t.task_id AND other.stage<>'FINAL') task_complete
FROM task_document d JOIN task t USING(task_id) JOIN document x USING(document_id)
JOIN guide_version g ON g.version_id=t.guide_version_id
LEFT JOIN doc_member m ON m.td_id=d.td_id AND m.user_id=#{uid} AND m.active
LEFT JOIN annotation_set s ON s.td_id=d.td_id AND s.owner_id=m.user_id
LEFT JOIN guide_ack a ON a.task_id=t.task_id AND a.user_id=m.user_id AND a.guide_version_id=t.guide_version_id
LEFT JOIN final_result f ON f.td_id=d.td_id
WHERE m.user_id IS NOT NULL OR t.creator_id=#{uid} ORDER BY t.created_at DESC,d.document_id
""")
  List<Row> tasks(String uid);

  @Select(
      """
      SELECT COUNT(*) FROM task t JOIN task_document d USING(task_id) JOIN doc_member m USING(td_id)
      WHERE t.guide_version_id=#{id} AND m.active AND m.user_id=#{uid}
      """)
  int authorized(String uid, String id);
}
