package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.WaitlistEntry;

public interface WaitlistEntryMapper extends BaseMapper<WaitlistEntry> {

    @Select("SELECT COUNT(*) FROM waitlist_entries WHERE ticket_type_id = #{ticketTypeId} " +
            "AND status IN ('WAITING','NOTIFIED') AND id < #{id}")
    long countAhead(@Param("ticketTypeId") Long ticketTypeId, @Param("id") Long id);

    @Select("SELECT * FROM waitlist_entries WHERE ticket_type_id = #{ticketTypeId} " +
            "AND status = 'WAITING' ORDER BY id ASC LIMIT 1")
    WaitlistEntry selectFirstWaiting(@Param("ticketTypeId") Long ticketTypeId);

    @Select("SELECT * FROM waitlist_entries WHERE ticket_type_id = #{ticketTypeId} " +
            "AND status IN ('WAITING','NOTIFIED') ORDER BY id ASC LIMIT 1")
    WaitlistEntry selectFirstActive(@Param("ticketTypeId") Long ticketTypeId);
}
