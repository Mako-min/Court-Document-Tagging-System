package court.annotation;

import court.Common.Row;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AnnotationSetMapper {
  @Select(
      "SELECT set_id FROM annotation_set WHERE td_id=#{td} AND owner_id=#{user} AND set_id=#{set}"
          + " FOR UPDATE")
  String lockOwned(String td, String user, String set);

  @Select("SELECT * FROM stage_draft WHERE set_id=#{set} AND stage=#{stage} FOR UPDATE")
  Row lockDraft(String set, String stage);

  @Select("SELECT * FROM stage_draft WHERE set_id=#{set} AND stage=#{stage}")
  Row draft(String set, String stage);

  @Insert(
      "INSERT INTO stage_draft(set_id,stage,revision,version_id)"
          + " VALUES(#{set},#{stage},1,#{version})")
  int create(String set, String stage, String version);

  @Update(
      "UPDATE stage_draft SET"
          + " revision=revision+1,version_id=#{version},graph_id=NULL,saved_at=NOW(3) WHERE"
          + " set_id=#{set} AND stage=#{stage} AND revision=#{revision}")
  int update(String set, String stage, String version, int revision);

  @Update(
      "UPDATE stage_draft SET graph_id=#{graph} WHERE set_id=#{set} AND stage='RELATION' AND"
          + " version_id=#{version}")
  int attach(String set, String version, String graph);
}
