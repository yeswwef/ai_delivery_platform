package com.sky.mapper;

import com.sky.entity.AiHandoffTicket;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface HandoffTicketMapper {

    String TICKET_COLS = "id, conversation_id as conversationId, user_id as userId, store_id as storeId, " +
            "status, trigger_type as triggerType, trigger_reason as triggerReason, agent_id as agentId, " +
            "assigned_at as assignedAt, closed_at as closedAt, closed_by as closedBy, close_reason as closeReason, " +
            "last_user_message_at as lastUserMessageAt, last_agent_message_at as lastAgentMessageAt, " +
            "awaiting_role as awaitingRole, awaiting_since as awaitingSince, " +
            "agent_reminded_at as agentRemindedAt, user_reminded_at as userRemindedAt, " +
            "rating, rating_comment as ratingComment, rated_at as ratedAt, " +
            "created_at as createdAt, updated_at as updatedAt";

    @Insert("insert into handoff_ticket (conversation_id, user_id, store_id, status, trigger_type, trigger_reason, created_at, updated_at) " +
            "values (#{conversationId}, #{userId}, #{storeId}, #{status}, #{triggerType}, #{triggerReason}, now(), now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiHandoffTicket ticket);

    @Select("select " + TICKET_COLS + " from handoff_ticket where id = #{id}")
    AiHandoffTicket getById(@Param("id") Long id);

    @Select("select " + TICKET_COLS + " from handoff_ticket where conversation_id = #{conversationId} and status in ('WAITING','ACTIVE') " +
            "order by id desc limit 1")
    AiHandoffTicket getActiveByConversation(@Param("conversationId") Long conversationId);

    @Select("select " + TICKET_COLS + " from handoff_ticket where conversation_id = #{conversationId} " +
            "and status = 'CLOSED' and rating is null order by id desc limit 1")
    AiHandoffTicket findLatestUnratedClosed(@Param("conversationId") Long conversationId);

    @Select("select count(*) from handoff_ticket where status = 'WAITING' and id < #{id}")
    int countWaitingBefore(@Param("id") Long id);

    @Select("select count(*) from handoff_ticket where status = 'WAITING'")
    int countWaiting();

    @Select("select count(*) from handoff_ticket where status = 'WAITING' and id < #{id} and store_id = #{storeId}")
    int countWaitingBeforeStore(@Param("id") Long id, @Param("storeId") Long storeId);

    @Select("select count(*) from handoff_ticket where status = 'ACTIVE'")
    int countActive();

    @Update("update handoff_ticket set status = 'CLOSED', closed_at = now(), close_reason = '用户取消转接', " +
            "awaiting_role = null, awaiting_since = null, updated_at = now() " +
            "where id = #{id} and status = 'WAITING'")
    int closeWaiting(@Param("id") Long id);

    @Select("select " + TICKET_COLS + " from handoff_ticket where status = 'WAITING' order by id asc limit 1")
    AiHandoffTicket oldestWaiting();

    @Select("select " + TICKET_COLS + " from handoff_ticket where status = 'WAITING' order by id asc")
    List<AiHandoffTicket> listWaiting();

    @Select("select " + TICKET_COLS + " from handoff_ticket where status = 'ACTIVE' and agent_id = #{agentId} order by id asc")
    List<AiHandoffTicket> listActiveByAgent(@Param("agentId") Long agentId);

    @Select("select " + TICKET_COLS + " from handoff_ticket where status = 'ACTIVE' " +
            "and awaiting_role is not null and awaiting_since is not null order by awaiting_since asc")
    List<AiHandoffTicket> listActiveForTimeout();

    @Update("update handoff_ticket set status = 'ACTIVE', agent_id = #{agentId}, assigned_at = now(), " +
            "awaiting_role = 'AGENT', awaiting_since = now(), agent_reminded_at = null, user_reminded_at = null, updated_at = now() " +
            "where id = #{id} and status = 'WAITING'")
    int assign(@Param("id") Long id, @Param("agentId") Long agentId);

    @Update("update handoff_ticket set status = 'CLOSED', closed_at = now(), closed_by = #{closedBy}, " +
            "close_reason = #{reason}, awaiting_role = null, awaiting_since = null, updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE' and agent_id = #{agentId}")
    int closeActive(@Param("id") Long id, @Param("agentId") Long agentId,
                    @Param("closedBy") Long closedBy, @Param("reason") String reason);

    @Update("update handoff_ticket set status = 'CLOSED', closed_at = now(), closed_by = null, " +
            "close_reason = #{reason}, awaiting_role = null, awaiting_since = null, updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE'")
    int autoCloseActive(@Param("id") Long id, @Param("reason") String reason);

    @Update("update handoff_ticket set status = 'WAITING', agent_id = null, assigned_at = null, " +
            "awaiting_role = null, awaiting_since = null, agent_reminded_at = null, user_reminded_at = null, updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE'")
    int requeue(@Param("id") Long id);

    @Update("update handoff_ticket set agent_id = #{toAgentId}, assigned_at = now(), " +
            "awaiting_role = 'AGENT', awaiting_since = now(), agent_reminded_at = null, user_reminded_at = null, updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE' and agent_id = #{fromAgentId}")
    int transfer(@Param("id") Long id, @Param("fromAgentId") Long fromAgentId, @Param("toAgentId") Long toAgentId);

    @Update("update handoff_ticket set last_user_message_at = now(), awaiting_role = 'AGENT', awaiting_since = now(), " +
            "agent_reminded_at = null, updated_at = now() where id = #{id} and status = 'ACTIVE'")
    int updateLastUserMessage(@Param("id") Long id);

    @Update("update handoff_ticket set last_agent_message_at = now(), awaiting_role = 'USER', awaiting_since = now(), " +
            "user_reminded_at = null, updated_at = now() where id = #{id} and status = 'ACTIVE'")
    int updateLastAgentMessage(@Param("id") Long id);

    @Update("update handoff_ticket set agent_reminded_at = now(), updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE'")
    int markAgentReminded(@Param("id") Long id);

    @Update("update handoff_ticket set user_reminded_at = now(), updated_at = now() " +
            "where id = #{id} and status = 'ACTIVE'")
    int markUserReminded(@Param("id") Long id);

    @Update("update handoff_ticket set rating = #{rating}, rating_comment = #{comment}, rated_at = now(), updated_at = now() " +
            "where id = #{id} and user_id = #{userId} and status = 'CLOSED' and rating is null")
    int rateTicket(@Param("id") Long id, @Param("userId") Long userId,
                   @Param("rating") String rating, @Param("comment") String comment);

    String VIEW_COLS = "t.id, t.id as ticketId, t.conversation_id as conversationId, t.user_id as userId, " +
            "u.name as userName, t.store_id as storeId, s.name as storeName, t.status, " +
            "t.trigger_type as triggerType, t.trigger_reason as triggerReason, t.agent_id as agentId, " +
            "(select e.name from employee e where e.id = t.agent_id) as agentName, " +
            "t.assigned_at as assignedAt, t.closed_at as closedAt, t.closed_by as closedBy, " +
            "t.close_reason as closeReason, t.rating, t.rating_comment as ratingComment, t.rated_at as ratedAt, " +
            "t.last_user_message_at as lastUserMessageAt, t.last_agent_message_at as lastAgentMessageAt, " +
            "t.awaiting_role as awaitingRole, t.awaiting_since as awaitingSince, " +
            "t.created_at as createdAt, t.updated_at as updatedAt, " +
            "(select m.content from ai_message m where m.conversation_id = t.conversation_id order by m.id desc limit 1) as lastMessage";

    String VIEW_FROM = " from handoff_ticket t left join `user` u on u.id = t.user_id " +
            "left join store s on s.id = t.store_id ";

    String HISTORY_WHERE = " where 1=1 " +
            "<if test='status != null and status != \"\"'> and t.status = #{status} </if>" +
            "<if test='rating != null and rating != \"\"'> and " +
            "<choose><when test='rating == \"UNRATED\"'> t.rating is null </when>" +
            "<otherwise> t.rating = #{rating} </otherwise></choose></if>" +
            "<if test='keyword != null and keyword != \"\"'> and (" +
            "cast(t.id as char) like concat('%', #{keyword}, '%') or u.name like concat('%', #{keyword}, '%') " +
            "or s.name like concat('%', #{keyword}, '%') or t.trigger_reason like concat('%', #{keyword}, '%') " +
            "or exists (select 1 from ai_message m2 where m2.conversation_id = t.conversation_id and m2.content like concat('%', #{keyword}, '%')))" +
            "</if>";

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'WAITING' order by t.id asc")
    List<Map<String, Object>> listWaitingViews();

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'ACTIVE' and t.agent_id = #{agentId} order by t.id asc")
    List<Map<String, Object>> listActiveViewsByAgent(@Param("agentId") Long agentId);

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'CLOSED' and t.agent_id = #{agentId} order by t.id desc limit 30")
    List<Map<String, Object>> listClosedViewsByAgent(@Param("agentId") Long agentId);

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.id = #{id}")
    Map<String, Object> getView(@Param("id") Long id);

    @Select("<script>select " + VIEW_COLS + VIEW_FROM + HISTORY_WHERE +
            " order by t.id desc limit #{limit} offset #{offset}</script>")
    List<Map<String, Object>> listHistoryViews(@Param("keyword") String keyword,
                                               @Param("status") String status,
                                               @Param("rating") String rating,
                                               @Param("limit") int limit,
                                               @Param("offset") int offset);

    @Select("<script>select count(*) " + VIEW_FROM + HISTORY_WHERE + "</script>")
    int countHistoryViews(@Param("keyword") String keyword,
                          @Param("status") String status,
                          @Param("rating") String rating);

    @Select("select " + VIEW_COLS + VIEW_FROM + "where t.status = 'CLOSED' " +
            "and t.closed_at >= #{start} and t.closed_at < #{end} " +
            "and (t.rating = 'UNSATISFIED' or t.close_reason like '%自动结束%') " +
            "order by t.closed_at desc limit #{limit}")
    List<Map<String, Object>> listQualityAlerts(@Param("start") LocalDateTime start,
                                                @Param("end") LocalDateTime end,
                                                @Param("limit") int limit);
}
