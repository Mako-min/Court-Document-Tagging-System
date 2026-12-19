package court.learning;

import court.Common.Row;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface LearningMapper {
  @Select(
      """
SELECT f.*,v.snapshot,v.text_id,v.guide_version_id,t.task_id,d.document_id,x.body,g.guide_id,g.definitions,s.graph_data,
m.role member_role, t.creator_id,
NOT EXISTS(SELECT 1 FROM task_document q WHERE q.task_id=t.task_id AND q.stage<>'FINAL') complete
FROM final_result f JOIN task_document d USING(td_id) JOIN task t USING(task_id)
JOIN work_version v ON v.version_id=f.relation_id JOIN text_version x ON x.text_id=v.text_id
JOIN guide_version g ON g.version_id=v.guide_version_id JOIN graph_version s ON s.graph_id=f.graph_id AND s.relation_version_id=f.relation_id
LEFT JOIN doc_member m ON m.td_id=f.td_id AND m.user_id=#{uid} AND m.active
WHERE f.final_id=#{id} AND (m.user_id IS NOT NULL OR t.creator_id=#{uid})
""")
  Row result(String id, String uid);

  @Select(
      "SELECT DISTINCT v.element_id FROM version_source s JOIN work_version v ON"
          + " v.version_id=s.source_version_id WHERE s.version_id=#{id} ORDER BY v.element_id")
  List<String> sources(String id);

  @Insert(
      "INSERT INTO export_record(export_id,final_id,actor,format)"
          + " VALUES(#{id},#{result},#{uid},#{format})")
  void export(String id, String result, String uid, String format);

  @Insert(
      "INSERT INTO import_record(import_id,actor,snapshot,object_map)"
          + " VALUES(#{id},#{uid},#{data},#{mapping})")
  void addImport(String id, String uid, String data, String mapping);

  @Select("SELECT * FROM import_record WHERE actor=#{uid} ORDER BY created_at DESC")
  List<Row> imports(String uid);

  @Select("SELECT * FROM import_record WHERE actor=#{uid} AND import_id=#{id}")
  Row imported(String id, String uid);

  @Insert(
      "INSERT INTO exercise(exercise_id,teacher,title,import_id,standard_id,standard_data)"
          + " VALUES(#{id},#{uid},#{title},#{src},#{std},#{data})")
  void exercise(String id, String uid, String title, String src, String std, String data);

  @Insert("INSERT INTO exercise_member VALUES(#{id},#{student})")
  void member(String id, String student);

  @Select(
      """
SELECT e.exercise_id,e.title,e.teacher,e.standard_id,e.standard_data FROM exercise e
WHERE e.teacher=#{uid} OR EXISTS(SELECT 1 FROM exercise_member m WHERE m.exercise_id=e.exercise_id AND m.student_id=#{uid}) ORDER BY e.created_at DESC
""")
  List<Row> exercises(String uid);

  @Select(
      """
SELECT m.student_id,a.attempt_id,a.snapshot,a.created_at FROM exercise_member m
LEFT JOIN student_attempt a ON a.exercise_id=m.exercise_id AND a.student_id=m.student_id AND a.submitted
WHERE m.exercise_id=#{id}
""")
  List<Row> progress(String id);

  @Select(
      "SELECT * FROM student_attempt WHERE exercise_id=#{id} AND student_id=#{uid} ORDER BY"
          + " revision DESC LIMIT 1")
  Row attempt(String id, String uid);

  @Select(
      "SELECT e.standard_data FROM exercise e JOIN exercise_member m USING(exercise_id) WHERE"
          + " exercise_id=#{id} AND student_id=#{uid} FOR UPDATE OF m")
  String lockExercise(String id, String uid);

  @Insert(
      "INSERT INTO student_attempt(attempt_id,exercise_id,student_id,revision,snapshot,submitted)"
          + " VALUES(#{attempt},#{id},#{uid},#{rev},#{data},#{submit})")
  void answer(String attempt, String id, String uid, int rev, String data, boolean submit);

  @Insert(
      "INSERT INTO trial_run(trial_id,creator,text_id,guide_id)"
          + " VALUES(#{id},#{uid},#{text},#{guide})")
  void trial(String id, String uid, String text, String guide);

  @Insert("INSERT INTO trial_submission(trial_id,annotator) VALUES(#{id},#{uid})")
  void participant(String id, String uid);

  @Select(
      """
SELECT r.*,g.definitions,g.title,x.body,s.submission_id,s.snapshot
FROM trial_run r JOIN guide_version g ON g.version_id=r.guide_id JOIN text_version x ON x.text_id=r.text_id
LEFT JOIN trial_submission s ON s.trial_id=r.trial_id AND s.annotator=#{uid}
WHERE r.creator=#{uid} OR s.annotator IS NOT NULL
""")
  List<Row> trials(String uid);

  @Select(
      "SELECT annotator submitted_by,submission_id,snapshot FROM trial_submission WHERE"
          + " trial_id=#{id} AND submission_id IS NOT NULL ORDER BY annotator")
  List<Row> trialInputs(String id);

  @Update(
      "UPDATE trial_submission SET submission_id=#{submission},submitted_at=NOW(3),snapshot=#{data}"
          + " WHERE trial_id=#{id} AND annotator=#{uid} AND submission_id IS NULL")
  int trialSubmit(String id, String uid, String submission, String data);

  @Update(
      "UPDATE trial_run SET calibration=#{data} WHERE trial_id=#{id} AND creator=#{uid} AND"
          + " calibration IS NULL")
  int calibrate(String id, String uid, String data);
}
