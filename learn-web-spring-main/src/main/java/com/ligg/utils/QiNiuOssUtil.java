package com.ligg.utils;

import com.qiniu.common.QiniuException;
import com.qiniu.http.Response;
import com.qiniu.storage.BucketManager;
import com.qiniu.storage.Configuration;
import com.qiniu.storage.Region;
import com.qiniu.storage.UploadManager;
import com.qiniu.util.Auth;

import java.io.InputStream;

/**
 * 七牛云对象存储工具。
 * 封装原项目使用的上传和文件管理操作。
 */
public class QiNiuOssUtil {

    // 七牛云账户的访问密钥
    private static String ACCESS_KEY;
    private static String SECRET_KEY;

    // 文件上传到的存储空间名称
    private static String BUCKET_NAME;

    // 负责上传文件
    private static UploadManager uploadManager;

    // 负责管理文件，后续删除旧头像时使用
    private static BucketManager bucketManager;

    /**
     * 初始化工具，调用上传方法前需要先执行。
     */
    public static void init(
            String accessKey,
            String secretKey,
            String bucketName
    ) {
        // 保存调用方传入的存储配置
        ACCESS_KEY = accessKey;
        SECRET_KEY = secretKey;
        BUCKET_NAME = bucketName;

        // 自动识别存储空间所在区域
        uploadManager = new UploadManager(
                new Configuration(Region.autoRegion())
        );

        // 使用访问密钥创建认证对象
        Auth auth = Auth.create(ACCESS_KEY, SECRET_KEY);

        // 创建文件管理对象，供后续删除等操作使用
        bucketManager = new BucketManager(
                auth,
                new Configuration(Region.autoRegion())
        );
    }

    /**
     * 生成向指定存储空间上传文件的凭证。
     */
    public static String getUpToken() {
        Auth auth = Auth.create(ACCESS_KEY, SECRET_KEY);

        return auth.uploadToken(BUCKET_NAME);
    }


    /**
     * 将输入流中的文件内容上传到七牛云。
     *
     * @param inputStream 待上传文件的内容
     * @param key         文件在存储空间中的名称
     * @return 七牛云返回的响应内容
     */
    public static String uploadFile(
            InputStream inputStream,
            String key
    ) throws QiniuException {
        // 使用上传凭证，将文件内容上传到指定名称
        Response response = uploadManager.put(
                inputStream,
                key,
                getUpToken(),
                null,
                null
        );

        // 返回七牛云的响应内容，注意它不是图片访问地址
        return response.bodyString();
    }

    /**
     * 删除指定存储空间中的文件。
     *
     * @param key 文件在空间中的名称，不是完整访问地址
     */
    public static void deleteFile(String key) throws QiniuException {
        // 使用初始化时创建的文件管理对象执行删除
        Response response = bucketManager.delete(BUCKET_NAME, key);

        // 释放本次请求的响应资源
        response.close();
    }

    /**
     * 上传视频，沿用原项目，将视频放在 videos/ 目录下。
     *
     * @param inputStream 视频文件内容
     * @param filename UUID 生成的文件名，包含扩展名
     * @return 七牛云返回的上传响应，不是视频访问地址
     */
    public static String uploadVideo(
            InputStream inputStream,
            String filename
    ) throws QiniuException {
        // 复用已有上传方法，实际保存的文件名带 videos/ 前缀
        return uploadFile(inputStream, "videos/" + filename);
    }
}