package court.annotation;

import court.Common.Row;
import org.apache.ibatis.annotations.*;

@Mapper
public interface VersionMapper {
  @Select("SELECT * FROM work_version WHERE version_id=#{id}")
  Row version(String id);

  @Select("SELECT * FROM graph_version WHERE graph_id=#{id}")
  Row graph(String id);

  @Insert(
      """
INSERT INTO work_version(version_id,td_id,set_id,kind,text_id,guide_version_id,cut_id,element_id,snapshot)
VALUES(#{id},#{d.td_id},#{owner},#{kind},#{d.text_id},#{d.guide_version_id},#{d.cut_id},#{element},#{data})
""")
  void add(String id, Row d, String owner, String kind, String element, String data);

  @Insert("INSERT INTO version_source VALUES(#{id},#{source})")
  void source(String id, String source);

  @Insert(
      "INSERT INTO graph_version(graph_id,relation_version_id,graph_data,format_ok)"
          + " VALUES(#{id},#{source},#{data},true)")
  void addGraph(String id, String source, String data);

  @Insert(
      """
INSERT INTO element SELECT v.version_id,e.* FROM work_version v,
JSON_TABLE(v.snapshot,'$.elements[*]' COLUMNS(
id VARCHAR(64) PATH '$.id', a INT PATH '$.start', b INT PATH '$.end',
category VARCHAR(64) PATH '$.category', typ VARCHAR(64) PATH '$.type', sub VARCHAR(64) PATH '$.subtype')) e
WHERE v.version_id=#{id}
""")
  void elements(String id);

  @Insert(
      """
INSERT INTO argument_relation SELECT v.version_id,r.* FROM work_version v,
JSON_TABLE(v.snapshot,'$.relations[*]' COLUMNS(id VARCHAR(64) PATH '$.id', typ VARCHAR(64) PATH '$.type', dir VARCHAR(40) PATH '$.direction')) r
WHERE v.version_id=#{id}
""")
  void relations(String id);

  @Insert(
      """
INSERT INTO relation_object SELECT v.version_id,r.id,r.pos,r.obj_role,
IF(r.kind='element',v.element_id,NULL),IF(r.kind='element',r.ref_id,NULL),
IF(r.kind='relation',v.version_id,NULL),IF(r.kind='relation',r.ref_id,NULL)
FROM work_version v, JSON_TABLE(v.snapshot,'$.relations[*]' COLUMNS(
id VARCHAR(64) PATH '$.id', NESTED PATH '$.objects[*]' COLUMNS(pos FOR ORDINALITY,
obj_role VARCHAR(32) PATH '$.role',kind VARCHAR(16) PATH '$.object_type',ref_id VARCHAR(64) PATH '$.object_id'))) r
WHERE v.version_id=#{id}
""")
  void objects(String id);
}
