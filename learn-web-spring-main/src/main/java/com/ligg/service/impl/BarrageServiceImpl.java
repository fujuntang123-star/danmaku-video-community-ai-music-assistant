package com.ligg.service.impl;

import com.ligg.mapper.BarrageMapper;
import com.ligg.mapper.VideoMapper;
import com.ligg.pojo.Barrage;
import com.ligg.service.BarrageService;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 弹幕业务实现。
 */
@Service
public class BarrageServiceImpl implements BarrageService {

    @Autowired
    private BarrageMapper barrageMapper;

    @Autowired
    private VideoMapper videoMapper;

    /**
     * 查询视频已有的弹幕，没有记录时返回空列表。
     */
    @Override
    public List<Barrage> getBarrage(Integer videoId) {
        return barrageMapper.getBarrage(videoId);
    }

    /**
     * 校验数据，并保存当前用户发送的弹幕。
     */
    @Override
    public String sendBarrage(Barrage barrage) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return "请先登录后再发送弹幕";
        }

        Integer videoId = barrage.getVideoId();

        if (videoId == null || videoId <= 0) {
            return "视频ID不正确";
        }

        String text = barrage.getText();

        if (text == null || text.isBlank()) {
            return "弹幕内容不能为空";
        }

        text = text.trim();

        // 与现有播放器配置保持一致，最多允许 100 个字符
        if (text.codePointCount(0, text.length()) > 100) {
            return "弹幕内容不能超过100个字符";
        }

        Double time = barrage.getTime();

        // time 表示视频播放秒数，必须是有效的非负数字
        if (time == null || !Double.isFinite(time) || time < 0) {
            return "弹幕时间不正确";
        }

        String color = barrage.getColor();

        // 未指定颜色时使用白色
        if (color == null || color.isBlank()) {
            color = "#ffffff";
        }

        // 接收播放器使用的六位十六进制颜色
        if (!color.matches("#[0-9a-fA-F]{6}")) {
            return "弹幕颜色格式不正确";
        }

        // 避免给不存在的视频写入弹幕
        if (videoMapper.findById(videoId.longValue()) == null) {
            return "视频不存在";
        }

        // 单独构造保存对象，只写入业务允许的字段
        Barrage saved = new Barrage();
        saved.setVideoId(videoId);

        // 发送者只能来自登录信息，不能信任前端传入的 userId
        saved.setUserId(
                Integer.valueOf(String.valueOf(claims.get("id")))
        );

        saved.setText(text);
        saved.setColor(color);
        saved.setTime(time);

        barrageMapper.sendBarrage(saved);

        return null;
    }
}