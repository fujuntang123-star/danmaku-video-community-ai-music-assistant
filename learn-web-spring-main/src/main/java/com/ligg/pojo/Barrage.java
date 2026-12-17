package com.ligg.pojo;

import lombok.Data;

import java.util.Date;

/**
 * 弹幕数据对象。
 * 属性名称沿用原项目，与现有前端读取的字段保持一致。
 */
@Data
public class Barrage {

    // 弹幕记录 ID
    private Integer id;

    // 弹幕所属的视频 ID
    private Integer videoId;

    // 发送弹幕的用户 ID
    private Integer userId;

    // 弹幕文字，前端通过 text 字段读取
    private String text;

    // 弹幕颜色，例如 #ffffff
    private String color;

    // 弹幕在视频中出现的时间，单位为秒，允许小数
    private Double time;

    // 这条弹幕记录的创建时间
    private Date createTime;
}