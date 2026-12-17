package com.ligg.pojo.music;

import java.util.Date;

/**
 * 歌曲实体类，用于保存一首歌曲的基本信息。
 */
public class Audio {

    /** 歌曲记录的唯一编号，通常对应数据库主键。 */
    private Integer id;

    /** 音频文件的名称。 */
    private String audioName;

    /** 音频文件的存储路径或访问地址。 */
    private String savePath;

    /** 歌曲名称。 */
    private String songName;

    /** 歌手名称。 */
    private String singer;

    /** 歌曲所属的音乐类型或风格。 */
    private String genre;

    /** 歌曲来源信息，例如专辑、平台或来源描述。 */
    private String source;

    /** 歌曲简介或描述。 */
    private String introduction;

    /** 歌词文件的存储路径或访问地址。 */
    private String lyricPath;

    /** 歌曲被收藏的次数。 */
    private Integer collectCount;

    /** 歌曲上传时间。 */
    private Date uploadTime;

    /** 歌曲封面图片的存储路径或访问地址。 */
    private String coverPath;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getAudioName() {
        return audioName;
    }

    public void setAudioName(String audioName) {
        this.audioName = audioName;
    }

    public String getSavePath() {
        return savePath;
    }

    public void setSavePath(String savePath) {
        this.savePath = savePath;
    }

    public String getSongName() {
        return songName;
    }

    public void setSongName(String songName) {
        this.songName = songName;
    }

    public String getSinger() {
        return singer;
    }

    public void setSinger(String singer) {
        this.singer = singer;
    }

    public String getGenre() {
        return genre;
    }

    public void setGenre(String genre) {
        this.genre = genre;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getIntroduction() {
        return introduction;
    }

    public void setIntroduction(String introduction) {
        this.introduction = introduction;
    }

    public String getLyricPath() {
        return lyricPath;
    }

    public void setLyricPath(String lyricPath) {
        this.lyricPath = lyricPath;
    }

    public Integer getCollectCount() {
        return collectCount;
    }

    public void setCollectCount(Integer collectCount) {
        this.collectCount = collectCount;
    }

    public Date getUploadTime() {
        return uploadTime;
    }

    public void setUploadTime(Date uploadTime) {
        this.uploadTime = uploadTime;
    }

    public String getCoverPath() {
        return coverPath;
    }

    public void setCoverPath(String coverPath) {
        this.coverPath = coverPath;
    }
}