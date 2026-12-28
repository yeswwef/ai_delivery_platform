package com.sky.agent.mapper;

import com.sky.agent.entity.AgentApproval;
import com.sky.agent.entity.AgentEvent;
import com.sky.agent.entity.AgentRun;
import com.sky.agent.entity.AgentStep;
import com.sky.entity.Orders;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface AgentRunMapper {

    @Insert("insert into agent_run(run_no,user_id,title,intent,status,risk_level,plan_json,context_json,result_summary," +
            "approval_required,created_at,updated_at) values(#{runNo},#{userId},#{title},#{intent},#{status}," +
            "#{riskLevel},#{planJson},#{contextJson},#{resultSummary},#{approvalRequired},#{createdAt},#{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertRun(AgentRun run);

    @Update("update agent_run set status=#{status}, plan_json=#{planJson}, result_summary=#{resultSummary}, " +
            "context_json=#{contextJson}, updated_at=#{updatedAt}, finished_at=#{finishedAt} where id=#{id}")
    int updateRun(AgentRun run);

    @Select("select * from agent_run where id=#{id}")
    AgentRun getRun(Long id);

    @Select("select * from agent_run where user_id=#{userId} order by id desc limit 50")
    List<AgentRun> listRuns(Long userId);

    @Select("select * from agent_run where status=#{status} order by id desc limit 100")
    List<AgentRun> listRunsByStatus(@Param("status") String status);

    @Insert("insert into agent_step(run_id,step_no,tool_name,title,args_json,status,result_json,error_message," +
            "started_at,finished_at) values(#{runId},#{stepNo},#{toolName},#{title},#{argsJson},#{status}," +
            "#{resultJson},#{errorMessage},#{startedAt},#{finishedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertStep(AgentStep step);

    @Update("update agent_step set status=#{status}, result_json=#{resultJson}, error_message=#{errorMessage}, " +
            "started_at=#{startedAt}, finished_at=#{finishedAt} where id=#{id}")
    int updateStep(AgentStep step);

    @Select("select * from agent_step where run_id=#{runId} order by step_no")
    List<AgentStep> listSteps(Long runId);

    @Insert("insert into agent_approval(run_id,approver_id,approver_name,decision,comment,created_at) " +
            "values(#{runId},#{approverId},#{approverName},#{decision},#{comment},#{createdAt})")
    int insertApproval(AgentApproval approval);

    @Select("select * from agent_approval where run_id=#{runId} order by id")
    List<AgentApproval> listApprovals(Long runId);

    @Insert("insert into agent_event(run_id,event_type,message,created_at) values(#{runId},#{eventType},#{message},#{createdAt})")
    int insertEvent(AgentEvent event);

    @Select("select * from agent_event where run_id=#{runId} order by id")
    List<AgentEvent> listEvents(Long runId);

    @Select("select * from orders where user_id=#{userId} order by order_time desc limit 1")
    Orders findLatestOrder(Long userId);

    @Select("select * from orders where id=#{id} and user_id=#{userId}")
    Orders findUserOrder(@Param("id") Long id, @Param("userId") Long userId);

    @Update("update orders set status=6, cancel_reason=#{reason}, cancel_time=now() " +
            "where id=#{id} and user_id=#{userId} and status in (1,2) and pay_status=1")
    int cancelPaidOrder(@Param("id") Long id, @Param("userId") Long userId, @Param("reason") String reason);

    @Update("update orders set status=6, cancel_reason=#{reason}, cancel_time=now() " +
            "where id=#{id} and user_id=#{userId} and status=1 and pay_status=0 and biz_type=1")
    int cancelUnpaidOrder(@Param("id") Long id, @Param("userId") Long userId, @Param("reason") String reason);

    @Select("select * from orders where user_id=#{userId} order by order_time desc limit #{limit}")
    List<Orders> listRecentOrders(@Param("userId") Long userId, @Param("limit") int limit);

    @Insert("insert into agent_order_urge(run_id,order_id,user_id,message,status,created_at) " +
            "values(#{runId},#{orderId},#{userId},#{message},'RECORDED',now())")
    int insertUrge(@Param("runId") Long runId, @Param("orderId") Long orderId,
                   @Param("userId") Long userId, @Param("message") String message);

    @Insert("insert into agent_refund_request(run_id,order_id,user_id,amount,reason,status,created_at) " +
            "values(#{runId},#{orderId},#{userId},#{amount},#{reason},'PENDING',now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertRefundRequest(com.sky.agent.entity.AgentRefundRequest request);

    @Select("<script>select r.id id,r.run_id runId,r.order_id orderId,r.user_id userId,r.store_id storeId," +
            "r.amount amount,r.reason reason,r.status status,r.created_at createdAt," +
            "r.approved_by approvedBy,r.approved_at approvedAt,r.remark remark," +
            "o.number orderNumber,o.amount orderAmount,o.status orderStatus,o.pay_status payStatus," +
            "o.refund_status refundStatus,o.cancel_reason orderCancelReason,u.name userName,s.name storeName " +
            "from agent_refund_request r left join orders o on o.id=r.order_id " +
            "left join user u on u.id=r.user_id left join store s on s.id=r.store_id " +
            "<where><if test='status != null and status != \"\"'>r.status=#{status}</if>" +
            "<if test='storeIds != null'>and r.store_id in <foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if></where>" +
            "order by r.id desc limit 100</script>")
    List<Map<String, Object>> listRefunds(@Param("status") String status, @Param("storeIds") List<Long> storeIds);

    @Select("select r.id id,r.run_id runId,r.order_id orderId,r.user_id userId,r.store_id storeId," +
            "r.amount amount,r.reason reason,r.status status,r.created_at createdAt," +
            "r.approved_by approvedBy,r.approved_at approvedAt,r.remark remark," +
            "o.number orderNumber,o.amount orderAmount,o.status orderStatus,o.pay_status payStatus," +
            "o.refund_status refundStatus,o.cancel_reason orderCancelReason,o.user_id orderUserId " +
            "from agent_refund_request r left join orders o on o.id=r.order_id where r.id=#{id}")
    Map<String, Object> getRefundById(@Param("id") Long id);

    @Update("update agent_refund_request set status='APPROVED',approved_by=#{operator},approved_at=now(),remark=#{remark} " +
            "where id=#{id} and status='PENDING'")
    int approveRefund(@Param("id") Long id, @Param("operator") String operator, @Param("remark") String remark);

    @Update("update agent_refund_request set status='REJECTED',approved_by=#{operator},approved_at=now(),remark=#{remark} " +
            "where id=#{id} and status='PENDING'")
    int rejectRefund(@Param("id") Long id, @Param("operator") String operator, @Param("remark") String remark);

    @Update("update agent_refund_request set status='REJECTED',approved_by=#{operator},approved_at=now(),remark=#{remark} " +
            "where order_id=#{orderId} and status='PENDING'")
    int rejectPendingRefundsByOrder(@Param("orderId") Long orderId, @Param("operator") String operator,
                                    @Param("remark") String remark);

    @Update("update orders set status=6,pay_status=2,refund_status=1,refund_time=now() where id=#{orderId} and pay_status=1")
    int markOrderRefunded(@Param("orderId") Long orderId);

    @Select("select id id,user_id userId,pay_status payStatus,status status,amount amount,refund_status refundStatus " +
            "from orders where id=#{orderId} and user_id=#{userId}")
    Map<String, Object> getOrderForUser(@Param("orderId") Long orderId, @Param("userId") Long userId);

    @Select("select r.id id,r.order_id orderId,r.user_id userId,r.amount amount,r.reason reason,r.status status," +
            "r.created_at createdAt,r.approved_by approvedBy,r.approved_at approvedAt,r.remark remark " +
            "from agent_refund_request r where r.order_id=#{orderId} and r.user_id=#{userId} order by r.id desc limit 1")
    Map<String, Object> latestRefund(@Param("orderId") Long orderId, @Param("userId") Long userId);

    @Select("select count(1) from agent_refund_request where order_id=#{orderId} and user_id=#{userId} and status='PENDING'")
    int countPendingRefund(@Param("orderId") Long orderId, @Param("userId") Long userId);

    @Select("select count(1) from agent_refund_request where order_id=#{orderId} and status='PENDING'")
    int countPendingRefundByOrder(@Param("orderId") Long orderId);

    @Insert("insert into agent_refund_request(run_id,order_id,user_id,store_id,amount,reason,status,created_at) " +
            "values(null,#{orderId},#{userId},#{storeId},#{amount},#{reason},'PENDING',now())")
    int insertUserRefund(@Param("orderId") Long orderId, @Param("userId") Long userId, @Param("storeId") Long storeId,
                         @Param("amount") java.math.BigDecimal amount, @Param("reason") String reason);

    @Select("select r.id from agent_refund_request r join orders o on o.id=r.order_id " +
            "left join delivery_task t on t.order_id=r.order_id " +
            "where r.status='PENDING' and r.created_at < #{cutoff} and o.pay_status=1 and o.status in (2,3) " +
            "and (t.id is null or t.status in ('WAIT_CALL','PENDING','ACCEPTED','ARRIVED_STORE')) " +
            "order by r.id asc limit 100")
    List<Long> listExpiredPendingRefunds(@Param("cutoff") java.time.LocalDateTime cutoff);

    @Update("update agent_refund_request set status='APPROVED',approved_by='SYSTEM',approved_at=now(),remark='超时10分钟未审核，自动通过' " +
            "where id=#{id} and status='PENDING' and created_at < #{cutoff}")
    int autoApproveRefund(@Param("id") Long id, @Param("cutoff") java.time.LocalDateTime cutoff);

    @Select("select order_id from agent_refund_request where id=#{id}")
    Long getRefundOrderId(@Param("id") Long id);

    @Insert("insert into agent_refund_request(run_id,order_id,user_id,store_id,amount,reason,status,created_at,approved_by,approved_at,remark) " +
            "values(null,#{orderId},#{userId},#{storeId},#{amount},#{reason},'APPROVED',now(),'USER',now(),'商家未接单，用户取消并直接退款')")
    int insertDirectRefund(@Param("orderId") Long orderId, @Param("userId") Long userId, @Param("storeId") Long storeId,
                           @Param("amount") java.math.BigDecimal amount, @Param("reason") String reason);

    @Insert("insert into agent_refund_request(run_id,order_id,user_id,store_id,amount,reason,status,created_at,approved_by,approved_at,remark) " +
            "values(null,#{orderId},#{userId},#{storeId},#{amount},#{reason},'APPROVED',now(),#{operator},now(),#{remark})")
    int insertMerchantDirectRefund(@Param("orderId") Long orderId, @Param("userId") Long userId,
                                   @Param("storeId") Long storeId,
                                   @Param("amount") java.math.BigDecimal amount, @Param("reason") String reason,
                                   @Param("operator") String operator, @Param("remark") String remark);
}
