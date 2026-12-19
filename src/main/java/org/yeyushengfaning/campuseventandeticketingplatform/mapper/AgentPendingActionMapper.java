package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.AgentPendingAction;

public interface AgentPendingActionMapper extends BaseMapper<AgentPendingAction> {

    @Select("SELECT * FROM agent_pending_actions WHERE id = #{id} FOR UPDATE")
    AgentPendingAction selectByIdForUpdate(@Param("id") Long id);
}
