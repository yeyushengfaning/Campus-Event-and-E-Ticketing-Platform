package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.TicketInventoryAudit;

public interface TicketInventoryAuditMapper extends BaseMapper<TicketInventoryAudit> {

    @Delete("DELETE FROM ticket_inventory_audits WHERE ticket_type_id = #{ticketTypeId}")
    int deleteByTicketTypeId(@Param("ticketTypeId") Long ticketTypeId);
}
