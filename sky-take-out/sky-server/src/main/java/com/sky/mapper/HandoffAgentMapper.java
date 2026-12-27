package com.sky.mapper;

import com.sky.entity.HandoffAgent;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface HandoffAgentMapper {

    String COLS = "id, employee_id as employeeId, display_name as displayName, status, " +
            "active_tickets as activeTickets, last_heartbeat as lastHeartbeat, " +
            "created_at as createdAt, updated_at as updatedAt";

    @Select("select " + COLS + " from handoff_agent where employee_id = #{employeeId} limit 1")
    HandoffAgent getByEmployeeId(@Param("employeeId") Long employeeId);

    @Insert("insert into handoff_agent (employee_id, display_name, status, active_tickets, last_heartbeat, created_at, updated_at) " +
            "values (#{employeeId}, #{displayName}, 'ONLINE', 0, now(), now(), now()) " +
            "on duplicate key update display_name = values(display_name), status = 'ONLINE', " +
            "last_heartbeat = now(), updated_at = now()")
    int upsertOnline(@Param("employeeId") Long employeeId, @Param("displayName") String displayName);

    @Update("update handoff_agent set status = 'OFFLINE', active_tickets = 0, updated_at = now() " +
            "where employee_id = #{employeeId}")
    int offline(@Param("employeeId") Long employeeId);

    @Update("update handoff_agent set last_heartbeat = now(), updated_at = now() " +
            "where employee_id = #{employeeId} and status = 'ONLINE'")
    int heartbeat(@Param("employeeId") Long employeeId);

    @Update("update handoff_agent set active_tickets = " +
            "(select count(*) from handoff_ticket t where t.agent_id = #{employeeId} and t.status = 'ACTIVE'), " +
            "updated_at = now() where employee_id = #{employeeId}")
    int reconcileActiveTickets(@Param("employeeId") Long employeeId);

    @Select("select " + COLS + " from handoff_agent " +
            "where status = 'ONLINE' and active_tickets < #{maxTickets} and last_heartbeat >= #{cutoff} " +
            "order by active_tickets asc, id asc limit 1 for update")
    HandoffAgent pickAvailable(@Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff);

    @Update("update handoff_agent set active_tickets = active_tickets + 1, updated_at = now() " +
            "where employee_id = #{employeeId} and status = 'ONLINE' and active_tickets < #{maxTickets}")
    int incrementLoad(@Param("employeeId") Long employeeId, @Param("maxTickets") int maxTickets);

    @Update("update handoff_agent set active_tickets = greatest(active_tickets - 1, 0), updated_at = now() " +
            "where employee_id = #{employeeId}")
    int decrementLoad(@Param("employeeId") Long employeeId);

    @Select("select " + COLS + " from handoff_agent " +
            "where status = 'ONLINE' and (last_heartbeat is null or last_heartbeat < #{cutoff})")
    List<HandoffAgent> listExpired(@Param("cutoff") LocalDateTime cutoff);

    @Select("select count(*) from handoff_agent where status = 'ONLINE' and last_heartbeat >= #{cutoff}")
    int countOnline(@Param("cutoff") LocalDateTime cutoff);

    @Select("select count(*) from handoff_agent where status = 'ONLINE' and active_tickets < #{maxTickets} " +
            "and last_heartbeat >= #{cutoff}")
    int countAvailable(@Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff);

    @Select("select " + COLS + " from handoff_agent " +
            "where status = 'ONLINE' and active_tickets < #{maxTickets} and last_heartbeat >= #{cutoff} " +
            "and employee_id <> #{excludeEmployeeId} order by active_tickets asc, id asc limit 1 for update")
    HandoffAgent pickAvailableExcluding(@Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff,
                                        @Param("excludeEmployeeId") Long excludeEmployeeId);

    @Select("select " + COLS + " from handoff_agent " +
            "where status = 'ONLINE' and last_heartbeat >= #{cutoff} order by active_tickets asc, id asc")
    List<HandoffAgent> listOnline(@Param("cutoff") LocalDateTime cutoff);

    @Select("select " + COLS + " from handoff_agent order by id asc")
    List<HandoffAgent> listAll();

    String A_COLS = "a.id, a.employee_id as employeeId, a.display_name as displayName, a.status, " +
            "a.active_tickets as activeTickets, a.last_heartbeat as lastHeartbeat, " +
            "a.created_at as createdAt, a.updated_at as updatedAt";

    String SCOPE_MATCH = " exists (select 1 from handoff_agent_scope s where s.employee_id = a.employee_id " +
            "and ((s.store_id is not null and s.store_id = #{storeId}) " +
            "or (s.store_id is null and s.merchant_id is not null and s.merchant_id = #{merchantId}))) ";

    String GLOBAL_MATCH = " not exists (select 1 from handoff_agent_scope s where s.employee_id = a.employee_id) ";

    @Select("<script>select " + A_COLS + " from handoff_agent a " +
            "where a.status = 'ONLINE' and a.active_tickets &lt; #{maxTickets} " +
            "and a.last_heartbeat &gt;= #{cutoff} and " + SCOPE_MATCH +
            "<if test='excludeEmployeeId != null'>and a.employee_id &lt;&gt; #{excludeEmployeeId} </if>" +
            "order by a.active_tickets asc, a.id asc limit 1 for update</script>")
    HandoffAgent pickScopedAvailable(@Param("storeId") Long storeId, @Param("merchantId") Long merchantId,
                                     @Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff,
                                     @Param("excludeEmployeeId") Long excludeEmployeeId);

    @Select("<script>select " + A_COLS + " from handoff_agent a " +
            "where a.status = 'ONLINE' and a.active_tickets &lt; #{maxTickets} " +
            "and a.last_heartbeat &gt;= #{cutoff} and " + GLOBAL_MATCH +
            "<if test='excludeEmployeeId != null'>and a.employee_id &lt;&gt; #{excludeEmployeeId} </if>" +
            "order by a.active_tickets asc, a.id asc limit 1 for update</script>")
    HandoffAgent pickGlobalAvailable(@Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff,
                                     @Param("excludeEmployeeId") Long excludeEmployeeId);

    @Select("select count(*) from handoff_agent a where a.status = 'ONLINE' and a.last_heartbeat >= #{cutoff} and " + SCOPE_MATCH)
    int countScopedOnline(@Param("storeId") Long storeId, @Param("merchantId") Long merchantId,
                          @Param("cutoff") LocalDateTime cutoff);

    @Select("select count(*) from handoff_agent a where a.status = 'ONLINE' and a.active_tickets < #{maxTickets} " +
            "and a.last_heartbeat >= #{cutoff} and " + SCOPE_MATCH)
    int countScopedAvailable(@Param("storeId") Long storeId, @Param("merchantId") Long merchantId,
                             @Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff);

    @Select("select count(*) from handoff_agent a where a.status = 'ONLINE' and a.last_heartbeat >= #{cutoff} and " + GLOBAL_MATCH)
    int countGlobalOnline(@Param("cutoff") LocalDateTime cutoff);

    @Select("select count(*) from handoff_agent a where a.status = 'ONLINE' and a.active_tickets < #{maxTickets} " +
            "and a.last_heartbeat >= #{cutoff} and " + GLOBAL_MATCH)
    int countGlobalAvailable(@Param("maxTickets") int maxTickets, @Param("cutoff") LocalDateTime cutoff);
}
