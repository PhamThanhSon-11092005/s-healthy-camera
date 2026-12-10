package db.migration;
import org.flywaydb.core.api.migration.*;import java.sql.*;import java.util.*;import java.nio.charset.StandardCharsets;
public class V6__incidents_and_notification_kinds extends BaseJavaMigration {
 @Override public Integer getChecksum(){return 601;}
 @Override public void migrate(Context context)throws Exception{
  Connection c=context.getConnection();boolean h2=c.getMetaData().getDatabaseProductName().equals("H2");
  String query=h2?"SELECT tc.CONSTRAINT_NAME,cc.CHECK_CLAUSE FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc ON tc.CONSTRAINT_CATALOG=cc.CONSTRAINT_CATALOG AND tc.CONSTRAINT_SCHEMA=cc.CONSTRAINT_SCHEMA AND tc.CONSTRAINT_NAME=cc.CONSTRAINT_NAME WHERE tc.TABLE_NAME='CARE_NOTIFICATIONS'":"SELECT conname,pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid='care_notifications'::regclass AND contype='c'";
  List<String> names=new ArrayList<>();try(var s=c.createStatement();var rows=s.executeQuery(query)){while(rows.next())if(rows.getString(2).toLowerCase(Locale.ROOT).contains("kind"))names.add(rows.getString(1));}
  try(var s=c.createStatement()){
   for(String name:names)s.execute("ALTER TABLE care_notifications DROP CONSTRAINT \""+name.replace("\"","\"\"")+"\"");
   s.execute("ALTER TABLE care_notifications ADD CONSTRAINT ck_notification_kind_v6 CHECK(kind IN ('SOS_REQUESTED','SOS_ACKNOWLEDGED','SHIFT_ASSIGNED','HANDOVER_SUBMITTED','HANDOVER_ACCEPTED','INCIDENT_OPENED','INCIDENT_STATUS_CHANGED','MEDICATION_DUE','APPOINTMENT_DUE'))");
   try(var input=getClass().getResourceAsStream("/db/ddl/incidents.sql")){String sql=new String(input.readAllBytes(),StandardCharsets.UTF_8);for(String command:sql.split(";"))if(!command.isBlank())s.execute(command);}
  }
 }
}
