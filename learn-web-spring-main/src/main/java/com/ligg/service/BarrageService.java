package com.ligg.service;

import com.ligg.pojo.Barrage;

import java.util.List;

/**
 * 弹幕业务接口。
 */
public interface BarrageService {

    /**
     * 查询指定视频的弹幕。
     */
    List<Barrage> getBarrage(Integer videoId);

    /**
     * 保存当前登录用户发送的弹幕。
     *
     * @return null 表示成功，否则返回失败原因
     */
    String sendBarrage(Barrage barrage);
}