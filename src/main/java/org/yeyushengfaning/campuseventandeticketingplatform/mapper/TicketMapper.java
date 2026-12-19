package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Ticket;

import java.time.LocalDateTime;

public interface TicketMapper extends BaseMapper<Ticket> {

    @Select("SELECT * FROM tickets WHERE id = #{id} FOR UPDATE")
    Ticket selectByIdForUpdate(@Param("id") Long id);

    @Update("UPDATE tickets SET status = 'USED', checked_in_at = #{checkedInAt} WHERE id = #{id} AND status = 'VALID'")
    int markUsed(@Param("id") Long id, @Param("checkedInAt") LocalDateTime checkedInAt);

    @Update("UPDATE tickets SET status = 'VOID', updated_at = NOW() WHERE registration_id = #{registrationId} AND status = 'VALID'")
    int voidByRegistration(@Param("registrationId") Long registrationId);
}
