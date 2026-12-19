package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.OrderEntity;

import java.time.LocalDateTime;

public interface OrderMapper extends BaseMapper<OrderEntity> {

    @Select("SELECT * FROM orders WHERE id = #{id} FOR UPDATE")
    OrderEntity selectByIdForUpdate(@Param("id") Long id);

    @Update("UPDATE orders SET status = 'PAID', paid_at = #{paidAt} WHERE id = #{id} AND status = 'PENDING_PAYMENT'")
    int markPaid(@Param("id") Long id, @Param("paidAt") LocalDateTime paidAt);

    @Update("UPDATE orders SET status = 'CANCELLED', updated_at = NOW() WHERE id = #{id} AND status = 'PENDING_PAYMENT'")
    int cancelPending(@Param("id") Long id);

    @Update("UPDATE orders SET status = 'REFUNDED', updated_at = NOW() WHERE id = #{id} AND status = 'PAID'")
    int markRefunded(@Param("id") Long id);
}
