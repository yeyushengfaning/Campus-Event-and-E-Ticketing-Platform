package org.yeyushengfaning.campuseventandeticketingplatform.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Select;
import org.yeyushengfaning.campuseventandeticketingplatform.entity.Event;

import java.util.List;

public interface EventMapper extends BaseMapper<Event> {

    @Select("SELECT DISTINCT category FROM events WHERE status = 'PUBLISHED' ORDER BY category")
    List<String> selectPublishedCategories();

    @Select("SELECT id FROM events WHERE status = 'PUBLISHED' ORDER BY id")
    List<Long> selectPublishedIds();
}
