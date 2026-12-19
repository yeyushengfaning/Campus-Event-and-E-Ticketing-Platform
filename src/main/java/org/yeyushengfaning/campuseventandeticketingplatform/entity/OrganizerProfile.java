package org.yeyushengfaning.campuseventandeticketingplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("organizer_profiles")
public class OrganizerProfile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String orgName;
    private String contact;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
