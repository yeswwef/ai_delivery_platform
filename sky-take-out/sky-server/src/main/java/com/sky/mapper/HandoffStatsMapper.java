package com.sky.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface HandoffStatsMapper {

    @Select("select count(*) as closedTickets, " +
            "coalesce(sum(case when t.rating is not null then 1 else 0 end), 0) as ratedTickets, " +
            "coalesce(sum(case when t.rating = 'SATISFIED' then 1 else 0 end), 0) as satisfied, " +
            "coalesce(sum(case when t.rating = 'UNSATISFIED' then 1 else 0 end), 0) as unsatisfied, " +
            "coalesce(sum(case when t.rating is null then 1 else 0 end), 0) as unrated, " +
            "coalesce(sum(case when t.close_reason like '%自动结束%' then 1 else 0 end), 0) as autoClosed, " +
            "round(avg(case when t.assigned_at is not null and t.closed_at is not null and t.closed_at >= t.assigned_at " +
            "then timestampdiff(second, t.assigned_at, t.closed_at) end)) as avgSessionSeconds, " +
            "round(avg(case when t.assigned_at is not null then timestampdiff(second, t.assigned_at, (" +
            "select min(m.created_at) from ai_message m where m.conversation_id = t.conversation_id " +
            "and m.role = 'agent' and m.created_at >= t.assigned_at)) end)) as avgFirstResponseSeconds " +
            "from handoff_ticket t where t.status = 'CLOSED' and t.closed_at >= #{start} and t.closed_at < #{end}")
    Map<String, Object> summary(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Select("select e.id as employeeId, coalesce(a.display_name, e.name) as displayName, " +
            "a.status as status, coalesce(a.active_tickets, 0) as activeTickets, " +
            "case when a.status = 'ONLINE' and a.last_heartbeat is not null and a.last_heartbeat >= #{cutoff} " +
            "then 1 else 0 end as online, " +
            "coalesce(s.closedTickets, 0) as closedTickets, coalesce(s.ratedTickets, 0) as ratedTickets, " +
            "coalesce(s.satisfied, 0) as satisfied, coalesce(s.unsatisfied, 0) as unsatisfied, " +
            "coalesce(s.unrated, 0) as unrated, coalesce(s.autoClosed, 0) as autoClosed, " +
            "s.avgSessionSeconds as avgSessionSeconds, s.avgFirstResponseSeconds as avgFirstResponseSeconds " +
            "from employee e " +
            "left join handoff_agent a on a.employee_id = e.id " +
            "left join (select t.agent_id, count(*) as closedTickets, " +
            "sum(case when t.rating is not null then 1 else 0 end) as ratedTickets, " +
            "sum(case when t.rating = 'SATISFIED' then 1 else 0 end) as satisfied, " +
            "sum(case when t.rating = 'UNSATISFIED' then 1 else 0 end) as unsatisfied, " +
            "sum(case when t.rating is null then 1 else 0 end) as unrated, " +
            "sum(case when t.close_reason like '%自动结束%' then 1 else 0 end) as autoClosed, " +
            "round(avg(case when t.assigned_at is not null and t.closed_at is not null and t.closed_at >= t.assigned_at " +
            "then timestampdiff(second, t.assigned_at, t.closed_at) end)) as avgSessionSeconds, " +
            "round(avg(case when t.assigned_at is not null then timestampdiff(second, t.assigned_at, (" +
            "select min(m.created_at) from ai_message m where m.conversation_id = t.conversation_id " +
            "and m.role = 'agent' and m.created_at >= t.assigned_at)) end)) as avgFirstResponseSeconds " +
            "from handoff_ticket t where t.status = 'CLOSED' and t.closed_at >= #{start} and t.closed_at < #{end} " +
            "and t.agent_id is not null group by t.agent_id) s on s.agent_id = e.id " +
            "where e.status = 1 and exists (select 1 from sys_role_permission rp " +
            "where rp.role_code = e.role_code and rp.perm_code = 'handoff:agent') " +
            "order by (case when a.status = 'ONLINE' and a.last_heartbeat is not null and a.last_heartbeat >= #{cutoff} " +
            "then 1 else 0 end) desc, coalesce(s.closedTickets, 0) desc, e.id asc")
    List<Map<String, Object>> agentStats(@Param("start") LocalDateTime start,
                                         @Param("end") LocalDateTime end,
                                         @Param("cutoff") LocalDateTime cutoff);
}
