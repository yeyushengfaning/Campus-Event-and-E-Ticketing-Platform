package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Registration;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface RegistrationMapper extends BaseMapper<Registration> {

    @Select("SELECT * FROM registrations WHERE id = #{id} FOR UPDATE")
    Registration selectByIdForUpdate(@Param("id") Long id);

    @Update("UPDATE registrations SET status = 'CANCELLED', cancelled_at = #{cancelledAt} " +
            "WHERE id = #{id} AND status IN ('CONFIRMED','PENDING_PAYMENT')")
    int cancelIfActive(@Param("id") Long id, @Param("cancelledAt") LocalDateTime cancelledAt);

    @Update("UPDATE registrations SET status = 'REFUNDED', cancelled_at = #{cancelledAt} " +
            "WHERE id = #{id} AND status = 'CONFIRMED'")
    int refundIfConfirmed(@Param("id") Long id, @Param("cancelledAt") LocalDateTime cancelledAt);

    @Update("UPDATE registrations SET status = 'CONFIRMED' WHERE id = #{id} AND status = 'PENDING_PAYMENT'")
    int confirmPending(@Param("id") Long id);

    @Update("UPDATE registrations SET status = 'EXPIRED' WHERE id = #{id} AND status = 'PENDING_PAYMENT'")
    int expirePending(@Param("id") Long id);

    @Update("UPDATE registrations SET order_id = #{orderId} WHERE id = #{id}")
    int linkOrder(@Param("id") Long id, @Param("orderId") Long orderId);

    @Update("UPDATE registrations SET status = 'CANCELLED', cancelled_at = #{cancelledAt} " +
            "WHERE user_id = #{userId} AND session_id = #{sessionId} AND status = 'WAITLISTED'")
    int cancelWaitlistedByUserAndSession(@Param("userId") Long userId, @Param("sessionId") Long sessionId,
                                         @Param("cancelledAt") LocalDateTime cancelledAt);

    @Select("SELECT r.* FROM registrations r JOIN event_sessions s ON r.session_id = s.id " +
            "WHERE r.user_id = #{userId} AND r.status IN ('CONFIRMED','PENDING_PAYMENT') " +
            "AND s.start_time < #{endTime} AND s.end_time > #{startTime} AND r.session_id <> #{excludeSessionId}")
    List<Registration> selectTimeConflicts(@Param("userId") Long userId,
                                           @Param("startTime") LocalDateTime startTime,
                                           @Param("endTime") LocalDateTime endTime,
                                           @Param("excludeSessionId") Long excludeSessionId);

    @Select("SELECT COUNT(*) FROM registrations WHERE user_id = #{userId} AND ticket_type_id = #{ticketTypeId} " +
            "AND status IN ('CONFIRMED','PENDING_PAYMENT')")
    long countUserTicketType(@Param("userId") Long userId, @Param("ticketTypeId") Long ticketTypeId);

    @Select("SELECT COUNT(*) FROM registrations WHERE event_id = #{eventId} AND status = 'CONFIRMED'")
    long countConfirmedByEvent(@Param("eventId") Long eventId);

    @Select("SELECT COUNT(*) FROM registrations WHERE event_id = #{eventId} AND status = 'WAITLISTED'")
    long countWaitlistByEvent(@Param("eventId") Long eventId);

    @Select("SELECT COUNT(*) FROM registrations WHERE event_id = #{eventId} AND status = 'PENDING_PAYMENT'")
    long countPendingByEvent(@Param("eventId") Long eventId);

    @Select("SELECT tt.id AS ticketTypeId, tt.name AS ticketTypeName, tt.kind AS kind, " +
            "COUNT(r.id) AS confirmedCount, tt.total_quota AS totalQuota, tt.remaining_quota AS remainingQuota " +
            "FROM ticket_types tt " +
            "LEFT JOIN registrations r ON r.ticket_type_id = tt.id AND r.status = 'CONFIRMED' " +
            "JOIN event_sessions s ON tt.session_id = s.id " +
            "WHERE s.event_id = #{eventId} " +
            "GROUP BY tt.id, tt.name, tt.kind, tt.total_quota, tt.remaining_quota ORDER BY tt.id")
    List<Map<String, Object>> statTicketTypesByEvent(@Param("eventId") Long eventId);

    @Select("SELECT COUNT(*) FROM registrations WHERE event_id = #{eventId} AND status = 'CONFIRMED'")
    long countConfirmedByEventForStat(@Param("eventId") Long eventId);

    @Select("SELECT COUNT(*) FROM registrations WHERE session_id = #{sessionId} AND status = 'CONFIRMED'")
    long countConfirmedBySession(@Param("sessionId") Long sessionId);
}
