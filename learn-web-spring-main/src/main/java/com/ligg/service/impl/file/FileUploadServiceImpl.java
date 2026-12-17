package com.ligg.service.impl.file;

import com.ligg.service.FileUploadService;
import com.ligg.utils.QiNiuOssUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.UUID;

/**
 * 图片上传业务。
 * 将图片上传到七牛云，再返回访问地址。
 */
@Service
public class FileUploadServiceImpl implements FileUploadService {

    @Value("${qiniu.access-key}")
    private String accessKey;

    @Value("${qiniu.secret-key}")
    private String secretKey;

    @Value("${qiniu.bucket-name}")
    private String bucketName;

    @Value("${qiniu.domain}")
    private String domain;

    @Override
    public String uploadImage(MultipartFile file) throws IOException {
        // 没有文件内容时，不继续上传
        if (file.isEmpty()) {
            throw new IllegalArgumentException("上传图片不能为空");
        }

        // 与当前前端头像上传的大小限制保持一致
        if (file.getSize() >= 10L * 1024 * 1024) {
            throw new IllegalArgumentException("图片大小必须小于10MB");
        }

        // 获取原始文件名，并检查是否包含扩展名
        String originalFilename = file.getOriginalFilename();

        if (originalFilename == null
                || originalFilename.lastIndexOf('.') < 0) {
            throw new IllegalArgumentException("图片文件名缺少扩展名");
        }

        String extension = originalFilename.substring(
                originalFilename.lastIndexOf('.')
        ).toLowerCase(Locale.ROOT);

        // 当前头像上传支持 JPG 和 PNG
        if (!extension.equals(".jpg")
                && !extension.equals(".jpeg")
                && !extension.equals(".png")) {
            throw new IllegalArgumentException("只支持JPG或PNG图片");
        }

        // 沿用原项目：使用 UUID 避免同名文件互相覆盖
        String uniqueFileName = UUID.randomUUID() + extension;

        // 使用当前项目配置初始化七牛云工具
        QiNiuOssUtil.init(accessKey, secretKey, bucketName);

        // 读取文件内容；结束后自动关闭输入流
        try (InputStream inputStream = file.getInputStream()) {
            QiNiuOssUtil.uploadFile(inputStream, uniqueFileName);
        }

        // 上传成功后，拼接并返回图片访问地址
        String baseDomain = domain.endsWith("/")
                ? domain.substring(0, domain.length() - 1)
                : domain;

        return baseDomain + "/" + uniqueFileName;
    }

    /**
     * 清理本项目上传的图片。
     * 外部图片地址、非本项目文件名不执行删除。
     */
    @Override
    public void deleteImage(String imageUrl) throws IOException {
        if (imageUrl == null || imageUrl.isBlank()) {
            return;
        }

        // 与上传时构造访问地址的方式保持一致
        String baseDomain = domain.endsWith("/")
                ? domain.substring(0, domain.length() - 1)
                : domain;

        String prefix = baseDomain + "/";

        // 外部图片不属于当前配置的存储空间，不清理
        if (!imageUrl.startsWith(prefix)) {
            return;
        }

        // 去掉访问域名，取得存储空间中的文件名
        String key = imageUrl.substring(prefix.length());

        // 只接受本项目图片上传方法生成的 UUID 文件名
        String filenamePattern =
                "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-"
                        + "[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|jpeg|png)";

        if (!key.matches(filenamePattern)) {
            return;
        }

        // 即使后端刚重启，也先初始化文件管理对象
        QiNiuOssUtil.init(accessKey, secretKey, bucketName);

        // 删除对应文件
        QiNiuOssUtil.deleteFile(key);
    }


    /**
     * 将视频上传到七牛云，并返回访问地址。
     */
    @Override
    public String uploadVideo(MultipartFile video) throws IOException {
        if (video.isEmpty()) {
            throw new IllegalArgumentException("视频文件不能为空");
        }

        // 与当前前端的上传限制一致：视频必须小于 20MB
        if (video.getSize() >= 20L * 1024 * 1024) {
            throw new IllegalArgumentException("视频大小必须小于20MB");
        }

        String originalFilename = video.getOriginalFilename();

        if (originalFilename == null
                || originalFilename.lastIndexOf('.') < 0) {
            throw new IllegalArgumentException("视频文件名缺少扩展名");
        }

        // 提取扩展名并统一转为小写
        String extension = originalFilename.substring(
                originalFilename.lastIndexOf('.')
        ).toLowerCase(Locale.ROOT);

        // 与当前前端允许选择的文件类型保持一致
        if (!extension.equals(".mp4")
                && !extension.equals(".mov")
                && !extension.equals(".avi")) {
            throw new IllegalArgumentException("只支持MP4、MOV或AVI视频");
        }

        // 使用 UUID，避免不同用户上传同名文件时互相覆盖
        String uniqueFilename = UUID.randomUUID() + extension;

        // 使用已有七牛云配置，无需另外配置一套密钥
        QiNiuOssUtil.init(accessKey, secretKey, bucketName);

        // 上传完成或发生异常时，自动关闭输入流
        try (InputStream inputStream = video.getInputStream()) {
            QiNiuOssUtil.uploadVideo(inputStream, uniqueFilename);
        }

        // 去掉域名末尾的斜杠，避免拼接出重复斜杠
        String baseDomain = domain.endsWith("/")
                ? domain.substring(0, domain.length() - 1)
                : domain;

        // 必须与工具类中实际上传的 videos/ 前缀一致
        return baseDomain + "/videos/" + uniqueFilename;
    }


    /**
     * 清理本项目上传的视频。
     * 只接受当前七牛域名下由本项目生成的 UUID 文件名。
     */
    @Override
    public void deleteVideo(String videoUrl) throws IOException {
        if (videoUrl == null || videoUrl.isBlank()) {
            return;
        }

        String baseDomain = domain.endsWith("/")
                ? domain.substring(0, domain.length() - 1)
                : domain;

        String prefix = baseDomain + "/videos/";

        // 外部链接不属于当前七牛空间，不执行删除
        if (!videoUrl.startsWith(prefix)) {
            return;
        }

        // 七牛存储 key 包含 videos/ 前缀，不是完整访问地址
        String key = "videos/" + videoUrl.substring(prefix.length());

        String filenamePattern =
                "(?i)videos/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-"
                        + "[0-9a-f]{4}-[0-9a-f]{12}\\.(mp4|mov|avi)";

        // 只删除本项目上传方法生成的视频名称
        if (!key.matches(filenamePattern)) {
            return;
        }

        QiNiuOssUtil.init(accessKey, secretKey, bucketName);
        QiNiuOssUtil.deleteFile(key);
    }
}