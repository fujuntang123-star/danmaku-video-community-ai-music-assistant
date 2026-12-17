package com.ligg.controller;

import com.ligg.pojo.Barrage;
import com.ligg.pojo.Result;
import com.ligg.service.BarrageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 弹幕接口。
 * 路径沿用原项目，与现有前端请求保持一致。
 */
@RestController
@RequestMapping("/user/barrage")
public class BarrageController {

    @Autowired
    private BarrageService barrageService;

    /**
     * 获取指定视频的弹幕。
     * 允许未登录用户查询。
     */
    @GetMapping("/get")
    public Result<List<Barrage>> getBarrage(
            @RequestParam("videoId") Integer videoId
    ) {
        if (videoId <= 0) {
            return Result.error("视频ID不正确");
        }

        return Result.success(barrageService.getBarrage(videoId));
    }

    /**
     * 发送弹幕。
     * 当前用户身份由登录拦截器验证。
     */
    @PostMapping("/send")
    public Result<String> sendBarrage(@RequestBody Barrage barrage) {
        String message = barrageService.sendBarrage(barrage);

        // 与评论接口一致：null 表示保存成功
        if (message == null) {
            return Result.success();
        }

        return Result.error(message);
    }
}