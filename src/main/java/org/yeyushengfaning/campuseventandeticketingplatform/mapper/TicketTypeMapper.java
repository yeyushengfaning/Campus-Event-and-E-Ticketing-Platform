package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;

public interface TicketTypeMapper extends BaseMapper<TicketType> {

    /**
     * 数据库层条件更新扣减名额，防超卖；返回 0 表示名额不足或票种不可用。
     */
    @Update("UPDATE ticket_types SET remaining_quota = remaining_quota - 1, version = version + 1 " +
            "WHERE id = #{id} AND remaining_quota >= 1 AND status = 'ACTIVE'")
    int deductQuota(@Param("id") Long id);

    /**
     * 数据库层条件更新回补名额，不超过总名额。
     */
    @Update("UPDATE ticket_types SET remaining_quota = remaining_quota + 1, version = version + 1 " +
            "WHERE id = #{id} AND remaining_quota < total_quota")
    int restoreQuota(@Param("id") Long id);

    /** 修改总名额：剩余名额按差额同步变化，且不低于 0。MySQL 单表 UPDATE 按从左到右求值，须先算 remaining_quota。 */
    @Update("UPDATE ticket_types SET remaining_quota = GREATEST(remaining_quota + (#{newTotal} - total_quota), 0), " +
            "total_quota = #{newTotal}, " +
            "version = version + 1 WHERE id = #{id} AND version = #{version}")
    int updateTotalQuota(@Param("id") Long id, @Param("newTotal") int newTotal, @Param("version") int version);
}
