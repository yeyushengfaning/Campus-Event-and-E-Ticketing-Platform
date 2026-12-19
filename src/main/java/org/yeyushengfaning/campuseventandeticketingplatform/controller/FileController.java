package org.yeyushengfaning.campuseventandeticketingplatform.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.yeyushengfaning.campuseventandeticketingplatform.common.ApiResponse;
import org.yeyushengfaning.campuseventandeticketingplatform.service.FileStorageService;

import java.util.Map;

@Tag(name = "文件上传")
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileStorageService fileStorageService;

    @Operation(summary = "上传图片（活动封面/头像），返回可访问的 /uploads URL")
    @PostMapping("/upload")
    public ApiResponse<Map<String, String>> upload(@RequestParam("file") MultipartFile file) {
        String url = fileStorageService.storeImage(file);
        return ApiResponse.ok(Map.of("url", url));
    }
}
