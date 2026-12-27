package com.sky.mapper;

import com.sky.entity.AiHandoffTicket;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface HandoffTicketMapper {

    @Insert("insert into handoff_ticket (conversation_id, user_id, store_id, status, trigger_type, trigger_reason, created_at, updated_at) " +
            "values (#{conversationId}, #{userId}, #{storeId}, #{status}, #{triggerType}, #{triggerReason}, now(), now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiHandoffTicket ticket);

    @Select("select id, conversation_id as conversationId, user_id as userId, store_id as storeId, " +
            "status, trigger_type as triggerType, trigger_reason as triggerReason, agent_id as agentId, " +
            "assigned_at as assignedAt, closed_at as closedAt, closed_by as closedBy, close_reason as closeReason, " +
            "created_at as createdAt, updated_at as updatedAt " +
            "from handoff_ticket where id = #{id}")
    AiHandoffTicket getById(@Param("id") Long id);

    @Select("select id, conversation_id as conversationId, user_id as userId, store_id as storeId, " +
            "status, trigger_type as triggerType, trigger_reason as triggerReason, agent_id as agentId, " +
            "assigned_at as assignedAt, closed_at as closedAt, closed_by as closedBy, close_reason as closeReason, " +
            "created_at as createdAt, updated_at as updatedAt " +
            "from handoff_ticket where conversation_id = #{conversationId} and status in ('WAITING','ACTIVE') " +
            "order by id desc limit 1")
    AiHandoffTicket getActiveByConversation(@Param("conversationId") Long conversationId);

    @Select("select count(*) from handoff_ticket where status = 'WAITING' and id < #{id}")
    int countWaitingBefore(@Param("id") Long id);

    @Select("select count(*) from handoff_ticket where status = 'WAITING'")
    int countWaiting();

    @Update("update handoff_ticket set status = 'CLOSED', closed_at = now(), close_reason = '用户取消转接', updated_at = now() " +
            "where id = #{id} and status = 'WAITING'")
    int closeWaiting(@Param("id") Long id);

    @Select("select id, conversation_id as conversationId, user_id as userId, store_id as storeId, " +
            "status, trigger_type as triggerType, trigger_reason as triggerReason, agent_id as agentId, " +
            "assigned_at as assignedAt, closed_at as closedAt, closed_by as closedBy, close_reason as closeReason, " +
            "created_at as createdAt, updated_at as updatedAt " +
            "from handoff_ticket where status = 'WAITING' order by id asc limit 1")
    AiHandoffTicket oldestWaiting();

    @Select("select id, conversation_id as conversationId, user_id as userId, store_id as storeId, " +
            "status, trigger_type as triggerType, trigger_reason as triggerReason, agent_id as agentId, " +
            "assigned_at as assignedAt, closed_at as closedAt, closed_by as closedBy, close_reason as closeReason, " +
            "created_at as createdAt, updated_at as updatedAt " +
            "from handoff_ticket where status = 'ACTIVE' and agent_id = #{agentId} order by id asc")
    List<AiHandoffTicket> listActiveByAgent(@Param("agentId") Long agentId);

    @Update("update handoff_ticket set status = 'ACTIVE', agent_id = #{agentId}, assigned_at = now(), updated_at = now() " +
            "where id = #{id} and status = 'WAITING'")
    int assign(@Param("id") Long id, @Param("agentId") Long agentId);

    @Update("update handoff_ticket set status = 'CLOSED', closed_at = now(), closed_by = #{closedBy}, " +
            "close_reason = #{reason}, updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE' and agent_id = #{agentId}")
    int closeActive(@Param("id") Long id, @Param("agentId") Long agentId,
                    @Param("closedBy") Long closedBy, @Param("reason") String reason);

    @Update("update handoff_ticket set status = 'WAITING', agent_id = null, assigned_at = null, updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE'")
    int requeue(@Param("id") Long id);

    String VIEW_COLS = "t.id, t.id as ticketId, t.conversation_id as conversationId, t.user_id as userId, " +
            "u.name as userName, t.store_id as storeId, s.name as storeName, t.status, " +
            "t.trigger_type as triggerType, t.trigger_reason as triggerReason, t.agent_id as agentId, " +
            "t.assigned_at as assignedAt, t.closed_at as closedAt, t.closed_by as closedBy, " +
            "t.close_reason as closeReason, t.created_at as createdAt, t.updated_at as updatedAt, " +
            "(select m.content from ai_message m where m.conversation_id = t.conversation_id order by m.id desc limit 1) as lastMessage";

    String VIEW_FROM = " from handoff_ticket t left join `user` u on u.id = t.user_id " +
            "left join store s on s.id = t.store_id ";

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'WAITING' order by t.id asc")
    List<Map<String, Object>> listWaitingViews();

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'ACTIVE' and t.agent_id = #{agentId} order by t.id asc")
    List<Map<String, Object>> listActiveViewsByAgent(@Param("agentId") Long agentId);

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'CLOSED' and t.agent_id = #{agentId} order by t.id desc limit 30")
    List<Map<String, Object>> listClosedViewsByAgent(@Param("agentId") Long agentId);

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.id = #{id}")
    Map<String, Object> getView(@Param("id") Long id);
}
