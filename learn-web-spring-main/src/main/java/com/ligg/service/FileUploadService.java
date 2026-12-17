package com.ligg.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 文件上传业务接口。
 */
public interface FileUploadService {

    /**
     * 上传图片，成功时返回访问地址。
     */
    String uploadImage(MultipartFile file) throws IOException;

    /**
     * 根据访问地址，清理本项目上传的图片。
     */
    void deleteImage(String imageUrl) throws IOException;

    String uploadVideo(MultipartFile video) throws IOException;


    /**
     * 根据访问地址，清理本项目上传的视频。
     */
    void deleteVideo(String videoUrl) throws IOException;
}