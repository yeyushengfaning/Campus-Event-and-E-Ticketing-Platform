package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketType;

public interface TicketTypeMapper extends BaseMapper<TicketType> {

    /**
     * 数据库层条件更新扣减名额，防超卖；返回 0 表示名额不足或票种不可用。
     * 这是单条 SQL 的原子条件更新（InnoDB 行锁保证读-判-写原子，相对扣减不会丢失更新），WHERE 中不校验 version；
     * version + 1 只是变更戳，用于让 updateTotalQuota 的版本号乐观锁能感知名额已被并发扣减。
     */
    @Update("UPDATE ticket_types SET remaining_quota = remaining_quota - 1, version = version + 1 " +
            "WHERE id = #{id} AND remaining_quota >= 1 AND status = 'ACTIVE'")
    int deductQuota(@Param("id") Long id);

    /**
     * 数据库层条件更新回补名额，不超过总名额。同样不依赖 version，version + 1 仅作为变更戳。
     */
    @Update("UPDATE ticket_types SET remaining_quota = remaining_quota + 1, version = version + 1 " +
            "WHERE id = #{id} AND remaining_quota < total_quota")
    int restoreQuota(@Param("id") Long id);

    /**
     * 修改总名额：真正的版本号乐观锁——调用方先读出 version，再带旧版本条件更新，影响 0 行需重读重试。
     * 剩余名额按差额同步变化且不低于 0；MySQL 单表 UPDATE 从左到右求值，须先算 remaining_quota。
     */
    @Update("UPDATE ticket_types SET remaining_quota = GREATEST(remaining_quota + (#{newTotal} - total_quota), 0), " +
            "total_quota = #{newTotal}, " +
            "version = version + 1 WHERE id = #{id} AND version = #{version}")
    int updateTotalQuota(@Param("id") Long id, @Param("newTotal") int newTotal, @Param("version") int version);
}
