package court;

import court.Common.Row;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AccountMapper {
  @Select("SELECT * FROM app_user WHERE login_name=#{login} AND active")
  Row login(String login);

  @Select("SELECT user_id,display_name,role FROM app_user WHERE user_id=#{id} AND active")
  Row user(String id);

  @Select("SELECT user_id,display_name,role FROM app_user WHERE active ORDER BY role,user_id")
  List<Row> users();

  @Insert(
      "INSERT INTO app_user(user_id,login_name,display_name,role,password_hash)"
          + " VALUES(#{id},#{login},#{name},#{role},#{hash})")
  void add(String id, String login, String name, String role, String hash);

  @Update("UPDATE app_user SET password_hash=#{hash} WHERE user_id=#{id}")
  void password(String id, String hash);

  @Insert(
      "INSERT INTO audit_event(actor_id,action,object_id,outcome)"
          + " VALUES(#{actor},#{action},#{id},#{outcome})")
  void audit(String actor, String action, String id, String outcome);

  @Select("SELECT * FROM audit_event ORDER BY event_id DESC LIMIT 200")
  List<Row> events();
}
