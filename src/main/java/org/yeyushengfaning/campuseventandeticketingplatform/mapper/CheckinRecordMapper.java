package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.CheckinRecord;

public interface CheckinRecordMapper extends BaseMapper<CheckinRecord> {

    @Select("SELECT * FROM checkin_records WHERE ticket_id = #{ticketId} FOR UPDATE")
    CheckinRecord selectByTicketIdForUpdate(@Param("ticketId") Long ticketId);

    @Select("SELECT COUNT(*) FROM checkin_records WHERE session_id = #{sessionId}")
    long countBySession(@Param("sessionId") Long sessionId);

    @Select("SELECT COUNT(*) FROM checkin_records c JOIN tickets t ON c.ticket_id = t.id " +
            "WHERE t.event_id = #{eventId} AND t.status = 'USED'")
    long countByEvent(@Param("eventId") Long eventId);
}
