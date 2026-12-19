package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.EventSession;

import java.time.LocalDateTime;

public interface EventSessionMapper extends BaseMapper<EventSession> {

    @Select("SELECT COUNT(*) FROM event_sessions WHERE venue_id = #{venueId} AND status = 'ACTIVE' " +
            "AND start_time < #{endTime} AND end_time > #{startTime} AND id <> #{excludeId}")
    long countVenueConflict(@Param("venueId") Long venueId, @Param("startTime") LocalDateTime startTime,
                            @Param("endTime") LocalDateTime endTime, @Param("excludeId") Long excludeId);
}
