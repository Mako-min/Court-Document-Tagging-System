package court;

import court.annotation.VersionMapper;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Seed implements ApplicationRunner {
  private final DataSource ds;
  private final AccountMapper users;
  private final VersionMapper versions;
  private final String password;

  public Seed(
      DataSource ds,
      AccountMapper users,
      VersionMapper versions,
      @Value("${app.seed-password}") String password) {
    this.ds = ds;
    this.users = users;
    this.versions = versions;
    this.password = password;
  }

  @Transactional
  public void run(ApplicationArguments args) {
    if (!users.users().isEmpty()) return;
    if (password.isBlank()) throw new IllegalArgumentException("首次启动请设置 SEED_PASSWORD");
    for (String[] row :
        new String[][] {
          {"ADMIN", "负责人", "ADMIN"},
          {"A", "标注员甲", "ANNOTATOR"},
          {"B", "标注员乙", "ANNOTATOR"},
          {"C", "裁定者", "REVIEWER"},
          {"E", "领域专家", "EXPERT"},
          {"T", "教师", "TEACHER"},
          {"S", "学生", "STUDENT"}
        }) users.add(row[0], row[0], row[1], row[2], Web.encode(password));
    var populator = new ResourceDatabasePopulator(new ClassPathResource("demo.sql"));
    populator.setSqlScriptEncoding("UTF-8");
    populator.execute(ds);
    for (String id : new String[] {"E-A", "E-B", "EL-A03", "EL-B02"}) versions.elements(id);
    for (String id : new String[] {"REL-A04", "REL-B03"}) {
      versions.relations(id);
      versions.objects(id);
    }
  }
}
