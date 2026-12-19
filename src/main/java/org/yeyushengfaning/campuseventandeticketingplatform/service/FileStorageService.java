package org.yeyushengfaning.campuseventandeticketingplatform.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.yeyushengfaning.campuseventandeticketingplatform.common.BizException;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ErrorCode;
import org.yeyushengfaning.campuseventandeticketingplatform.config.AppProperties;
import org.yeyushengfaning.campuseventandeticketingplatform.util.NoGenerator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 本地图片存储：活动封面与头像，保存到 app.upload.dir 下并通过 /uploads/** 暴露。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif");
    private static final Map<String, String> CONTENT_TYPE_EXT = Map.of(
            "image/jpeg", "jpg",
            "image/jpg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final AppProperties appProperties;

    public String storeImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_INVALID, "请选择要上传的图片");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BizException(ErrorCode.FILE_INVALID, "图片大小不能超过 5MB");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = "";
        int dot = original.lastIndexOf('.');
        if (dot >= 0 && dot < original.length() - 1) {
            ext = original.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (ext.isEmpty()) {
            ext = CONTENT_TYPE_EXT.getOrDefault(contentType, "");
        }
        if (!ALLOWED_EXT.contains(ext) || (!contentType.isEmpty() && !contentType.startsWith("image/") && !"application/octet-stream".equals(contentType))) {
            throw new BizException(ErrorCode.FILE_INVALID, "仅支持 jpg、png、webp、gif 图片");
        }
        String day = LocalDate.now().format(DAY);
        String filename = NoGenerator.ticketNo().substring(2) + "_" + System.nanoTime() % 100000 + "." + ext;
        Path base = Paths.get(appProperties.getUpload().getDir()).toAbsolutePath().normalize();
        Path dir = base.resolve("images").resolve(day);
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(filename).normalize();
            if (!target.startsWith(base)) {
                throw new BizException(ErrorCode.FILE_INVALID, "非法的文件路径");
            }
            file.transferTo(target.toFile());
            return "/uploads/images/" + day + "/" + filename;
        } catch (IOException e) {
            log.error("保存上传图片失败", e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "图片保存失败，请稍后重试");
        }
    }
}
