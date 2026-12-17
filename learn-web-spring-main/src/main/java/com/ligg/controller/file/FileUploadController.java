package com.ligg.controller.file;

import com.ligg.pojo.Result;
import com.ligg.service.FileUploadService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.ligg.utils.ThreadLocalUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.ligg.mapper.anime.AnimeMapper;
import org.springframework.web.bind.annotation.DeleteMapping;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.io.IOException;

/**
 * 文件上传接口。
 */
@Slf4j
@RestController
@RequestMapping("/file")
public class FileUploadController {
    @Autowired
    private FileUploadService fileUploadService;

    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private AnimeMapper animeMapper;
    /**
     * 上传图片，返回图片访问地址。
     */
    @PostMapping("/uploadImage")
    public Result<String> handleImageUpload(
            @RequestParam("image") MultipartFile file
    ) throws IOException {
        String imageUrl = fileUploadService.uploadImage(file);
        rememberPendingUpload(imageUrl);
        return Result.success(imageUrl);
    }
    /**
     * 上传视频，返回视频访问地址。
     * video 与前端上传组件的 name="video" 对应。
     */
    @PostMapping("/uploadVideo")
    public Result<String> handleVideoUpload(
            @RequestParam("video") MultipartFile video
    ) throws IOException {
        String videoUrl = fileUploadService.uploadVideo(video);
        rememberPendingUpload(videoUrl);
        return Result.success(videoUrl);
    }

    /**
     * 记录当前登录用户上传的临时文件，供后续取消或移除时校验归属。
     */
    private void rememberPendingUpload(String fileUrl) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            throw new IllegalStateException("无法识别当前上传用户");
        }

        String key = "pending-upload:"
                + claims.get("id")
                + ":"
                + fileUrl;

        try {
            // 临时上传记录保留七天，之后由后续清理接口验证归属
            redisTemplate.opsForValue().set(
                    key,
                    "1",
                    7,
                    TimeUnit.DAYS
            );
        } catch (Exception e) {
            // 文件已上传，记录失败时保留上传结果并记日志
            log.warn("临时上传文件归属记录失败：{}", fileUrl, e);
        }
    }


    /**
     * 清理当前账号上传、且尚未被数据库内容引用的临时文件。
     */
    @DeleteMapping("/pending")
    public Result<Boolean> cleanupPendingUpload(
            @RequestParam("url") String fileUrl
    ) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return Result.error("无法识别当前用户");
        }

        // 上传时使用相同的账号 ID 和文件地址登记临时文件
        String key = "pending-upload:"
                + claims.get("id")
                + ":"
                + fileUrl;

        if (!Boolean.TRUE.equals(redisTemplate.hasKey(key))) {
            return Result.error("临时文件不存在或不属于当前用户");
        }

        try {
            // 已被头像、视频、番剧等数据库内容引用时，只清除临时标记
            if (animeMapper.countFileReferences(fileUrl) > 0) {
                redisTemplate.delete(key);
                return Result.success(false);
            }

            // 视频地址带有 videos/ 前缀，其他上传地址按图片处理
            if (fileUrl.contains("/videos/")) {
                fileUploadService.deleteVideo(fileUrl);
            } else {
                fileUploadService.deleteImage(fileUrl);
            }

            // 云端删除成功后移除临时归属标记
            redisTemplate.delete(key);
            return Result.success(true);
        } catch (Exception e) {
            log.error("清理临时上传文件失败：{}", fileUrl, e);
            return Result.error("云端文件清理失败，请稍后重试");
        }
    }
}