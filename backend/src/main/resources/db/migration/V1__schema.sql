CREATE TABLE app_user (
 user_id VARCHAR(64) PRIMARY KEY, login_name VARCHAR(64) NOT NULL UNIQUE,
 password_hash VARCHAR(100) NOT NULL, display_name VARCHAR(64) NOT NULL, role VARCHAR(20) NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE material (
 file_key VARCHAR(64) PRIMARY KEY, filename VARCHAR(255) NOT NULL, file_hash CHAR(64) NOT NULL,
 body MEDIUMTEXT NOT NULL, owner_id VARCHAR(64) NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(owner_id) REFERENCES app_user(user_id), INDEX(file_hash)
);
CREATE TABLE guide_version (
 version_id VARCHAR(64) PRIMARY KEY, guide_id VARCHAR(64) NOT NULL, revision INT NOT NULL,
 title VARCHAR(200) NOT NULL, definitions JSON NOT NULL, file_key VARCHAR(64),
 status VARCHAR(20) NOT NULL, created_by VARCHAR(64) NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(file_key) REFERENCES material(file_key), FOREIGN KEY(created_by) REFERENCES app_user(user_id),
 UNIQUE(guide_id,revision)
);
CREATE TABLE document (
 document_id VARCHAR(64) PRIMARY KEY, case_no VARCHAR(120) NOT NULL, title VARCHAR(200) NOT NULL,
 case_metadata JSON NOT NULL, file_key VARCHAR(64) NOT NULL, created_by VARCHAR(64) NOT NULL,
 FOREIGN KEY(file_key) REFERENCES material(file_key), FOREIGN KEY(created_by) REFERENCES app_user(user_id), INDEX(case_no)
);
CREATE TABLE text_version (
 text_id VARCHAR(64) PRIMARY KEY, document_id VARCHAR(64) NOT NULL, source_id VARCHAR(64),
 body MEDIUMTEXT NOT NULL, confirmed_by VARCHAR(64), created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(document_id) REFERENCES document(document_id), FOREIGN KEY(source_id) REFERENCES text_version(text_id),
 FOREIGN KEY(confirmed_by) REFERENCES app_user(user_id), UNIQUE(document_id,text_id)
);
CREATE TABLE text_correction (
 text_id VARCHAR(64) PRIMARY KEY, source_id VARCHAR(64) NOT NULL, source_start INT NOT NULL, source_end INT NOT NULL,
 candidate_text MEDIUMTEXT, corrected_end INT NOT NULL, FOREIGN KEY(text_id) REFERENCES text_version(text_id),
 FOREIGN KEY(source_id) REFERENCES text_version(text_id), CHECK(source_start>=0 AND source_end>source_start)
);
CREATE TABLE task (
 task_id VARCHAR(64) PRIMARY KEY, title VARCHAR(200) NOT NULL, guide_version_id VARCHAR(64) NOT NULL,
 creator_id VARCHAR(64) NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(creator_id) REFERENCES app_user(user_id), FOREIGN KEY(guide_version_id) REFERENCES guide_version(version_id)
);
CREATE TABLE task_document (
 td_id VARCHAR(64) PRIMARY KEY, task_id VARCHAR(64) NOT NULL, document_id VARCHAR(64) NOT NULL, text_id VARCHAR(64) NOT NULL,
 stage VARCHAR(20) NOT NULL DEFAULT 'CUT', revision INT NOT NULL DEFAULT 0, cut_id VARCHAR(64), decision_version VARCHAR(64),
 FOREIGN KEY(task_id) REFERENCES task(task_id), FOREIGN KEY(document_id,text_id) REFERENCES text_version(document_id,text_id),
 UNIQUE(task_id,document_id), INDEX(task_id,stage)
);
CREATE TABLE doc_member (
 td_id VARCHAR(64) NOT NULL, user_id VARCHAR(64) NOT NULL, role VARCHAR(20) NOT NULL, active BOOLEAN DEFAULT TRUE,
 PRIMARY KEY(td_id,user_id), FOREIGN KEY(td_id) REFERENCES task_document(td_id), FOREIGN KEY(user_id) REFERENCES app_user(user_id)
);
CREATE TABLE guide_ack (
 task_id VARCHAR(64) NOT NULL, user_id VARCHAR(64) NOT NULL, guide_version_id VARCHAR(64) NOT NULL,
 confirmed_at DATETIME(3) DEFAULT NOW(3), PRIMARY KEY(task_id,user_id,guide_version_id),
 FOREIGN KEY(task_id) REFERENCES task(task_id), FOREIGN KEY(user_id) REFERENCES app_user(user_id),
 FOREIGN KEY(guide_version_id) REFERENCES guide_version(version_id)
);
CREATE TABLE annotation_set (
 set_id VARCHAR(64) PRIMARY KEY, td_id VARCHAR(64) NOT NULL, owner_id VARCHAR(64) NOT NULL, reviewed_id VARCHAR(64),
 UNIQUE(td_id,owner_id), FOREIGN KEY(td_id,owner_id) REFERENCES doc_member(td_id,user_id)
);
CREATE TABLE work_version (
 version_id VARCHAR(64) PRIMARY KEY, td_id VARCHAR(64) NOT NULL, set_id VARCHAR(64), kind VARCHAR(24) NOT NULL,
 text_id VARCHAR(64) NOT NULL, guide_version_id VARCHAR(64) NOT NULL, cut_id VARCHAR(64), element_id VARCHAR(64),
 snapshot JSON NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(td_id) REFERENCES task_document(td_id), FOREIGN KEY(set_id) REFERENCES annotation_set(set_id),
 FOREIGN KEY(text_id) REFERENCES text_version(text_id), FOREIGN KEY(guide_version_id) REFERENCES guide_version(version_id),
 FOREIGN KEY(cut_id) REFERENCES work_version(version_id), FOREIGN KEY(element_id) REFERENCES work_version(version_id)
);
ALTER TABLE annotation_set ADD FOREIGN KEY(reviewed_id) REFERENCES work_version(version_id);
ALTER TABLE task_document ADD FOREIGN KEY(cut_id) REFERENCES work_version(version_id),
 ADD FOREIGN KEY(decision_version) REFERENCES work_version(version_id);
CREATE TABLE version_source (
 version_id VARCHAR(64) NOT NULL, source_version_id VARCHAR(64) NOT NULL, PRIMARY KEY(version_id,source_version_id),
 FOREIGN KEY(version_id) REFERENCES work_version(version_id), FOREIGN KEY(source_version_id) REFERENCES work_version(version_id)
);
CREATE TABLE element (
 version_id VARCHAR(64) NOT NULL, local_id VARCHAR(64) NOT NULL, start_pos INT NOT NULL, end_pos INT NOT NULL,
 category VARCHAR(64) NOT NULL, element_type VARCHAR(64) NOT NULL, subtype VARCHAR(64),
 PRIMARY KEY(version_id,local_id), FOREIGN KEY(version_id) REFERENCES work_version(version_id),
 CHECK(start_pos>=0 AND end_pos>start_pos), INDEX(version_id,start_pos,end_pos)
);
CREATE TABLE argument_relation (
 version_id VARCHAR(64) NOT NULL, local_id VARCHAR(64) NOT NULL, relation_type VARCHAR(64) NOT NULL, direction VARCHAR(40) NOT NULL,
 PRIMARY KEY(version_id,local_id), FOREIGN KEY(version_id) REFERENCES work_version(version_id)
);
CREATE TABLE relation_object (
 version_id VARCHAR(64) NOT NULL, relation_id VARCHAR(64) NOT NULL, seq INT NOT NULL, role VARCHAR(32) NOT NULL,
 element_version VARCHAR(64), element_id VARCHAR(64), nested_version VARCHAR(64), nested_id VARCHAR(64),
 PRIMARY KEY(version_id,relation_id,seq), FOREIGN KEY(version_id,relation_id) REFERENCES argument_relation(version_id,local_id),
 FOREIGN KEY(element_version,element_id) REFERENCES element(version_id,local_id),
 FOREIGN KEY(nested_version,nested_id) REFERENCES argument_relation(version_id,local_id),
 CHECK((element_id IS NOT NULL AND element_version IS NOT NULL AND nested_id IS NULL AND nested_version IS NULL)
 OR (nested_id IS NOT NULL AND nested_version IS NOT NULL AND nested_version=version_id AND element_id IS NULL AND element_version IS NULL))
);
CREATE TABLE graph_version (
 graph_id VARCHAR(64) PRIMARY KEY, relation_version_id VARCHAR(64) NOT NULL, graph_data JSON NOT NULL,
 format_ok BOOLEAN NOT NULL, created_at DATETIME(3) DEFAULT NOW(3), UNIQUE(graph_id,relation_version_id),
 FOREIGN KEY(relation_version_id) REFERENCES work_version(version_id)
);
CREATE TABLE stage_draft (
 set_id VARCHAR(64) NOT NULL, stage VARCHAR(20) NOT NULL, revision INT NOT NULL, version_id VARCHAR(64) NOT NULL,
 graph_id VARCHAR(64), saved_at DATETIME(3) DEFAULT NOW(3), PRIMARY KEY(set_id,stage),
 FOREIGN KEY(set_id) REFERENCES annotation_set(set_id), FOREIGN KEY(version_id) REFERENCES work_version(version_id),
 FOREIGN KEY(graph_id,version_id) REFERENCES graph_version(graph_id,relation_version_id), CHECK(revision>=0)
);
CREATE TABLE stage_submission (
 submission_id VARCHAR(64) PRIMARY KEY, set_id VARCHAR(64) NOT NULL, stage VARCHAR(20) NOT NULL,
 source_revision INT NOT NULL, request_id VARCHAR(64) NOT NULL, request_hash CHAR(64) NOT NULL,
 submitted_by VARCHAR(64) NOT NULL, submitted_at DATETIME(3) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED',
 version_id VARCHAR(64) NOT NULL, reviewed_element_version_id VARCHAR(64), relation_version_id VARCHAR(64), graph_id VARCHAR(64),
 UNIQUE(set_id,request_id), UNIQUE(set_id,stage,source_revision), INDEX(set_id,stage,submitted_at),
 FOREIGN KEY(set_id) REFERENCES annotation_set(set_id), FOREIGN KEY(submitted_by) REFERENCES app_user(user_id),
 FOREIGN KEY(version_id) REFERENCES work_version(version_id), FOREIGN KEY(reviewed_element_version_id) REFERENCES work_version(version_id),
 FOREIGN KEY(graph_id,relation_version_id) REFERENCES graph_version(graph_id,relation_version_id),
 CHECK(stage IN ('ELEMENT','CUT','RELATION') AND source_revision>=0),
 CHECK(stage<>'RELATION' OR (graph_id IS NOT NULL AND relation_version_id IS NOT NULL AND relation_version_id=version_id AND reviewed_element_version_id IS NOT NULL))
);
CREATE TABLE comparison (
 cmp_id VARCHAR(64) PRIMARY KEY, td_id VARCHAR(64) NOT NULL, stage VARCHAR(20) NOT NULL, revision INT NOT NULL,
 rules VARCHAR(20) NOT NULL DEFAULT 'v1', report JSON NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(td_id) REFERENCES task_document(td_id)
);
CREATE TABLE comparison_input (
 cmp_id VARCHAR(64) NOT NULL, submission_id VARCHAR(64) NOT NULL, annotator_id VARCHAR(64) NOT NULL,
 PRIMARY KEY(cmp_id,submission_id), UNIQUE(cmp_id,annotator_id), FOREIGN KEY(cmp_id) REFERENCES comparison(cmp_id),
 FOREIGN KEY(submission_id) REFERENCES stage_submission(submission_id), FOREIGN KEY(annotator_id) REFERENCES app_user(user_id)
);
CREATE TABLE decision (
 decision_id VARCHAR(64) PRIMARY KEY, cmp_id VARCHAR(64) NOT NULL UNIQUE, td_id VARCHAR(64) NOT NULL,
 actor_id VARCHAR(64) NOT NULL, request_id VARCHAR(64) NOT NULL, request_hash CHAR(64) NOT NULL, result_id VARCHAR(64),
 details JSON NOT NULL, receipt JSON NOT NULL, decided_at DATETIME(3) DEFAULT NOW(3), UNIQUE(td_id,actor_id,request_id),
 FOREIGN KEY(cmp_id) REFERENCES comparison(cmp_id), FOREIGN KEY(actor_id) REFERENCES app_user(user_id),
 FOREIGN KEY(td_id) REFERENCES task_document(td_id), FOREIGN KEY(result_id) REFERENCES work_version(version_id)
);
CREATE TABLE review_note (
 note_id VARCHAR(64) PRIMARY KEY, td_id VARCHAR(64) NOT NULL, cmp_id VARCHAR(64), author VARCHAR(64) NOT NULL,
 expert_id VARCHAR(64), status VARCHAR(20) NOT NULL, content TEXT NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(td_id) REFERENCES task_document(td_id), FOREIGN KEY(author) REFERENCES app_user(user_id),
 FOREIGN KEY(expert_id) REFERENCES app_user(user_id), FOREIGN KEY(cmp_id) REFERENCES comparison(cmp_id)
);
CREATE TABLE note_reply (
 reply_id VARCHAR(64) PRIMARY KEY, note_id VARCHAR(64) NOT NULL, author VARCHAR(64) NOT NULL, content TEXT NOT NULL,
 action VARCHAR(20) NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(note_id) REFERENCES review_note(note_id), FOREIGN KEY(author) REFERENCES app_user(user_id)
);
CREATE TABLE final_result (
 final_id VARCHAR(64) PRIMARY KEY, td_id VARCHAR(64) NOT NULL UNIQUE, relation_id VARCHAR(64) NOT NULL,
 graph_id VARCHAR(64) NOT NULL, confirmed_by VARCHAR(64) NOT NULL, confirmed_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(td_id) REFERENCES task_document(td_id), FOREIGN KEY(graph_id,relation_id) REFERENCES graph_version(graph_id,relation_version_id),
 FOREIGN KEY(confirmed_by) REFERENCES app_user(user_id)
);
CREATE TABLE export_record (
 export_id VARCHAR(64) PRIMARY KEY, final_id VARCHAR(64) NOT NULL, actor VARCHAR(64) NOT NULL, format VARCHAR(16) NOT NULL,
 created_at DATETIME(3) DEFAULT NOW(3), FOREIGN KEY(final_id) REFERENCES final_result(final_id), FOREIGN KEY(actor) REFERENCES app_user(user_id)
);
CREATE TABLE import_record (
 import_id VARCHAR(64) PRIMARY KEY, actor VARCHAR(64) NOT NULL, snapshot JSON NOT NULL, object_map JSON NOT NULL,
 created_at DATETIME(3) DEFAULT NOW(3), FOREIGN KEY(actor) REFERENCES app_user(user_id)
);
CREATE TABLE exercise (
 exercise_id VARCHAR(64) PRIMARY KEY, teacher VARCHAR(64) NOT NULL, title VARCHAR(200) NOT NULL, import_id VARCHAR(64) NOT NULL,
 standard_id VARCHAR(64) NOT NULL UNIQUE, standard_data JSON NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(teacher) REFERENCES app_user(user_id), FOREIGN KEY(import_id) REFERENCES import_record(import_id)
);
CREATE TABLE exercise_member (
 exercise_id VARCHAR(64) NOT NULL, student_id VARCHAR(64) NOT NULL, PRIMARY KEY(exercise_id,student_id),
 FOREIGN KEY(exercise_id) REFERENCES exercise(exercise_id), FOREIGN KEY(student_id) REFERENCES app_user(user_id)
);
CREATE TABLE student_attempt (
 attempt_id VARCHAR(64) PRIMARY KEY, exercise_id VARCHAR(64) NOT NULL, student_id VARCHAR(64) NOT NULL, revision INT NOT NULL,
 snapshot JSON NOT NULL, submitted BOOLEAN NOT NULL, created_at DATETIME(3) DEFAULT NOW(3),
 FOREIGN KEY(exercise_id,student_id) REFERENCES exercise_member(exercise_id,student_id), UNIQUE(exercise_id,student_id,revision)
);
CREATE TABLE trial_run (
 trial_id VARCHAR(64) PRIMARY KEY, creator VARCHAR(64) NOT NULL, text_id VARCHAR(64) NOT NULL, guide_id VARCHAR(64) NOT NULL,
 calibration JSON, FOREIGN KEY(creator) REFERENCES app_user(user_id), FOREIGN KEY(text_id) REFERENCES text_version(text_id),
 FOREIGN KEY(guide_id) REFERENCES guide_version(version_id)
);
CREATE TABLE trial_submission (
 trial_id VARCHAR(64) NOT NULL, annotator VARCHAR(64) NOT NULL, submission_id VARCHAR(64), snapshot JSON, submitted_at DATETIME(3),
 PRIMARY KEY(trial_id,annotator), FOREIGN KEY(trial_id) REFERENCES trial_run(trial_id), FOREIGN KEY(annotator) REFERENCES app_user(user_id)
);
CREATE TABLE audit_event (
 event_id BIGINT AUTO_INCREMENT PRIMARY KEY, actor_id VARCHAR(64) NOT NULL, action VARCHAR(64) NOT NULL, object_id VARCHAR(64) NOT NULL,
 occurred_at DATETIME(3) DEFAULT NOW(3), outcome VARCHAR(32) DEFAULT 'OK', INDEX(object_id,occurred_at)
);
