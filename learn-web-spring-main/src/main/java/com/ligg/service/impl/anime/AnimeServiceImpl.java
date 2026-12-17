package com.ligg.service.impl.anime;

import com.ligg.mapper.anime.AnimeMapper;
import com.ligg.pojo.Anime;
import com.ligg.service.AnimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.ligg.pojo.PageBean;
import java.util.List;
import com.ligg.mapper.user.UserMapper;
import com.ligg.pojo.user.User;
import com.ligg.utils.ThreadLocalUtil;
import com.ligg.dto.AnimeDto;
import java.util.Map;
import com.ligg.pojo.AnimeEpisode;
import com.ligg.pojo.Result;
import com.ligg.service.FileUploadService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.Objects;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Date;
/**
 * 番剧业务实现。
 */
@Service
public class AnimeServiceImpl implements AnimeService {


    private static final Logger log =
            LoggerFactory.getLogger(AnimeServiceImpl.class);

    @Autowired
    private FileUploadService fileUploadService;
    @Autowired
    private AnimeMapper animeMapper;

    @Autowired
    private UserMapper userMapper;
    /**
     * 沿用原项目：只查询推荐标记为 1 的番剧。
     */
    @Override
    public List<Anime> Carousel() {
        return animeMapper.Carousel(1);
    }
    /**
     * 分页查询全部番剧。
     * 处理方式与前面的视频管理、搜索分页一致。
     */
    @Override
    public PageBean<Anime> list(Integer pageNum, Integer pageSize) {
        try {
            // 设置分页后，立即执行目标查询
            PageHelper.startPage(pageNum, pageSize);

            List<Anime> animeList = animeMapper.list();

            // 分页插件提供总条数和当前页数据
            Page<Anime> page = (Page<Anime>) animeList;

            PageBean<Anime> result = new PageBean<>();

            // 全部番剧的数量，供前端计算分页
            result.setTotal(page.getTotal());

            // 当前页的番剧资料
            result.setItems(page.getResult());

            return result;
        } finally {
            // 确保分页上下文被清理
            PageHelper.clearPage();
        }
    }


    /**
     * 创建番剧：只有管理员可以执行。
     */
    @Override
    public String publishAnime(Anime anime) {
        // 登录拦截器已经把当前用户的身份信息放入 ThreadLocal
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return "请先登录";
        }

        String username = (String) claims.get("username");

        // 从数据库读取角色，不能依赖前端传来的管理员标记
        User currentUser = userMapper.findByUserName(username);

        if (currentUser == null) {
            return "用户不存在";
        }

        if (!"admin".equals(currentUser.getRole())) {
            return "用户没有权限发布动漫";
        }

        // 检查标题，并去掉首尾空白
        if (anime.getTitle() == null || anime.getTitle().isBlank()) {
            return "番剧标题不能为空";
        }

        String title = anime.getTitle().trim();

        if (title.length() > 255) {
            return "番剧标题不能超过255个字符";
        }

        // 封面字段保存图片地址，图片本身由已有上传接口处理
        if (anime.getCoverImage() == null
                || anime.getCoverImage().isBlank()) {
            return "请上传番剧封面";
        }

        String coverImage = anime.getCoverImage().trim();

        if (coverImage.length() > 255) {
            return "封面地址不能超过255个字符";
        }

        // 数据库中的状态只允许以下三种
        String status = anime.getStatus();

        // 先检查空值，再判断是否属于数据库允许的状态
        if (status == null
                || !List.of("ongoing", "completed", "hiatus").contains(status)) {
            return "请选择有效的番剧状态";
        }

        anime.setTitle(title);
        anime.setCoverImage(coverImage);

        // 执行数据库插入；创建时间由 SQL 设置
        animeMapper.publishAnime(anime);

        return null;
    }


    /**
     * 将两张表的查询结果组合成详情响应。
     */
    @Override
    public AnimeDto findEpisode(Long animeId) {
        // 第一次查询：获取番剧基本资料
        Anime anime = animeMapper.findAnimeById(animeId);

        if (anime == null) {
            return null;
        }

        AnimeDto detail = new AnimeDto();

        // 将番剧基本资料放入响应对象
        detail.setAnimeId(anime.getAnimeId());
        detail.setTitle(anime.getTitle());
        detail.setCoverImage(anime.getCoverImage());
        detail.setDescription(anime.getDescription());
        detail.setReleaseDate(anime.getReleaseDate());
        detail.setStatus(anime.getStatus());

        // 第二次查询：获取这个番剧下面的所有剧集
        // MyBatis 查询不到记录时返回空列表，因此新番剧的 episodes 为 []
        detail.setEpisodes(animeMapper.findEpisodeById(animeId));

        return detail;
    }

    /**
     * 添加番剧剧集。
     * 沿用原项目的管理员权限检查和保存流程，并补充参数校验。
     */
    @Override
    public Result<String> publishEpisode(AnimeEpisode episode) {
        // 获取登录拦截器保存的当前用户身份
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String username = (String) claims.get("username");
        User currentUser = userMapper.findByUserName(username);

        // 从数据库确认角色，只有管理员可以添加剧集
        if (currentUser == null
                || !"admin".equals(currentUser.getRole())) {
            return Result.error("用户没有权限发布动漫");
        }

        // 确认这集所属的番剧存在
        Long animeId = episode.getAnimeId();

        if (animeId == null || animeId <= 0) {
            return Result.error("番剧编号不正确");
        }

        if (animeMapper.findAnimeById(animeId) == null) {
            return Result.error("番剧不存在");
        }

        // 集数必须是正整数
        Integer episodeNumber = episode.getEpisodeNumber();

        if (episodeNumber == null || episodeNumber <= 0) {
            return Result.error("集数必须大于0");
        }

        // 与前端表单一致，标题限制为1至50个字符
        String title = episode.getEpisodeTitle();

        if (title == null || title.isBlank()) {
            return Result.error("剧集标题不能为空");
        }

        title = title.trim();

        if (title.length() > 50) {
            return Result.error("剧集标题不能超过50个字符");
        }

        // 检查封面地址，数据库 image 字段最长255个字符
        String image = episode.getEpisodeImage();

        if (image == null || image.isBlank()) {
            return Result.error("请先上传剧集封面");
        }

        image = image.trim();

        if (image.length() > 255) {
            return Result.error("封面地址不能超过255个字符");
        }

        // 检查视频地址，数据库 url 字段最长255个字符
        String video = episode.getEpisodeVideo();

        if (video == null || video.isBlank()) {
            return Result.error("请先上传剧集视频");
        }

        video = video.trim();

        if (video.length() > 255) {
            return Result.error("视频地址不能超过255个字符");
        }

        // 保存整理后的字段
        episode.setEpisodeTitle(title);
        episode.setEpisodeImage(image);
        episode.setEpisodeVideo(video);

        // 当前表单没有填写上映日期，默认使用本次发布的日期
        if (episode.getAirDate() == null) {
            episode.setAirDate(new Date());
        }

        // 当前表单不提交时长，本次先保存为空
        episode.setDuration(null);

        // 将剧集资料写入数据库
        animeMapper.publishEpisode(episode);

        return Result.success();
    }

    /**
     * 修改番剧基本资料。
     */
    @Override
    public Result<String> update(Long animeId, Anime anime) {
        // 获取当前登录用户
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String username = (String) claims.get("username");
        User currentUser = userMapper.findByUserName(username);

        // 修改番剧也需要在后端检查管理员权限
        if (currentUser == null
                || !"admin".equals(currentUser.getRole())) {
            return Result.error("用户没有权限修改番剧");
        }

        // 防止修改已经不存在的番剧
        if (animeMapper.findAnimeById(animeId) == null) {
            return Result.error("番剧不存在");
        }

        // 标题不能为空，并限制数据库字段长度
        String title = anime.getTitle();

        if (title == null || title.isBlank()) {
            return Result.error("番剧标题不能为空");
        }

        title = title.trim();

        if (title.length() > 255) {
            return Result.error("番剧标题不能超过255个字符");
        }

        // 封面保存的是图片地址
        String coverImage = anime.getCoverImage();

        if (coverImage == null || coverImage.isBlank()) {
            return Result.error("请上传番剧封面");
        }

        coverImage = coverImage.trim();

        if (coverImage.length() > 255) {
            return Result.error("封面地址不能超过255个字符");
        }

        // 状态必须与数据库枚举一致
        String status = anime.getStatus();

        if (status == null
                || !List.of("ongoing", "completed", "hiatus")
                .contains(status)) {
            return Result.error("请选择有效的番剧状态");
        }

        // 使用路径中的编号，确定要更新的数据库记录
        anime.setAnimeId(animeId);
        anime.setTitle(title);
        anime.setCoverImage(coverImage);

        // 简介允许留空；首播日期允许为 null
        // Mapper 会把本次表单中的值更新到数据库
        animeMapper.update(anime);

        return Result.success();
    }

    /**
     * 删除番剧、关联剧集记录，并清理不再被引用的本项目云文件。
     */
    @Override
    public Result<String> delete(Long animeId) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String username = (String) claims.get("username");
        User currentUser = userMapper.findByUserName(username);

        if (currentUser == null
                || !"admin".equals(currentUser.getRole())) {
            return Result.error("用户没有权限删除番剧");
        }

        // 先读出资料和剧集，数据库删除后就无法再取这些文件地址
        Anime anime = animeMapper.findAnimeById(animeId);

        if (anime == null) {
            return Result.error("番剧不存在或已被删除");
        }

        List<AnimeEpisode> episodes =
                animeMapper.findEpisodeById(animeId);

        Set<String> imageUrls = new LinkedHashSet<>();
        Set<String> videoUrls = new LinkedHashSet<>();

        if (anime.getCoverImage() != null) {
            imageUrls.add(anime.getCoverImage());
        }

        if (episodes != null) {
            for (AnimeEpisode episode : episodes) {
                if (episode.getEpisodeImage() != null) {
                    imageUrls.add(episode.getEpisodeImage());
                }

                if (episode.getEpisodeVideo() != null) {
                    videoUrls.add(episode.getEpisodeVideo());
                }
            }
        }

        // 按项目数据库外键配置，删除番剧时级联删除剧集记录
        int deletedRows = animeMapper.delete(animeId);

        if (deletedRows != 1) {
            return Result.error("番剧删除失败");
        }

        int failedFiles = 0;
        int retainedFiles = 0;

        // 图片只会删除当前七牛域名下符合项目命名规则的文件
        for (String imageUrl : imageUrls) {
            try {
                if (animeMapper.countFileReferences(imageUrl) > 0) {
                    retainedFiles++;
                    continue;
                }

                fileUploadService.deleteImage(imageUrl);
            } catch (Exception e) {
                failedFiles++;
                log.error("清理番剧图片失败，文件地址：{}", imageUrl, e);
            }
        }

        // 视频同样只会删除当前七牛域名下的本项目文件
        for (String videoUrl : videoUrls) {
            try {
                if (animeMapper.countFileReferences(videoUrl) > 0) {
                    retainedFiles++;
                    continue;
                }

                fileUploadService.deleteVideo(videoUrl);
            } catch (Exception e) {
                failedFiles++;
                log.error("清理番剧视频失败，文件地址：{}", videoUrl, e);
            }
        }

        if (failedFiles > 0) {
            return Result.success(
                    "番剧记录已删除，但有 "
                            + failedFiles
                            + " 个云文件清理失败，请查看后端日志"
            );
        }

        if (retainedFiles > 0) {
            return Result.success(
                    "番剧已删除；有 "
                            + retainedFiles
                            + " 个仍被其他内容引用的文件已保留"
            );
        }

        return Result.success();
    }

    /**
     * 修改一集剧集资料，并清理不再被引用的旧封面或视频。
     */
    @Override
    public Result<String> updateEpisode(
            Long animeId,
            Long episodeId,
            AnimeEpisode episode) {

        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String username = (String) claims.get("username");
        User currentUser = userMapper.findByUserName(username);

        if (currentUser == null
                || !"admin".equals(currentUser.getRole())) {
            return Result.error("用户没有权限修改剧集");
        }

        // 同时确认剧集编号属于路径中的这部番剧
        AnimeEpisode oldEpisode =
                animeMapper.findEpisodeForUpdate(animeId, episodeId);

        if (oldEpisode == null) {
            return Result.error("剧集不存在");
        }

        Integer number = episode.getEpisodeNumber();

        if (number == null || number <= 0) {
            return Result.error("集数必须大于0");
        }

        if (animeMapper.countEpisodeNumber(animeId, episodeId, number) > 0) {
            return Result.error("该集数已存在");
        }

        String title = episode.getEpisodeTitle();

        if (title == null || title.isBlank()) {
            return Result.error("剧集标题不能为空");
        }

        title = title.trim();

        if (title.length() > 50) {
            return Result.error("剧集标题不能超过50个字符");
        }

        String image = episode.getEpisodeImage();
        String video = episode.getEpisodeVideo();

        if (image == null || image.isBlank()) {
            return Result.error("请上传剧集封面");
        }

        if (video == null || video.isBlank()) {
            return Result.error("请上传剧集视频");
        }

        image = image.trim();
        video = video.trim();

        if (image.length() > 255 || video.length() > 255) {
            return Result.error("封面或视频地址不能超过255个字符");
        }

        episode.setEpisodeTitle(title);
        episode.setEpisodeImage(image);
        episode.setEpisodeVideo(video);

        int updatedRows = animeMapper.updateEpisode(episode);

        if (updatedRows != 1) {
            return Result.error("剧集更新失败");
        }

        // 只有地址被替换且旧地址不再被其他记录使用，才清理旧文件
        int failedFiles = 0;
        int retainedFiles = 0;

        String oldImage = oldEpisode.getEpisodeImage();

        if (oldImage != null && !Objects.equals(oldImage, image)) {
            try {
                if (animeMapper.countFileReferences(oldImage) > 0) {
                    retainedFiles++;
                } else {
                    fileUploadService.deleteImage(oldImage);
                }
            } catch (Exception e) {
                failedFiles++;
                log.error("清理剧集旧封面失败，文件地址：{}", oldImage, e);
            }
        }

        String oldVideo = oldEpisode.getEpisodeVideo();

        if (oldVideo != null && !Objects.equals(oldVideo, video)) {
            try {
                if (animeMapper.countFileReferences(oldVideo) > 0) {
                    retainedFiles++;
                } else {
                    fileUploadService.deleteVideo(oldVideo);
                }
            } catch (Exception e) {
                failedFiles++;
                log.error("清理剧集旧视频失败，文件地址：{}", oldVideo, e);
            }
        }

        if (failedFiles > 0) {
            return Result.success(
                    "剧集资料已更新，但有 "
                            + failedFiles
                            + " 个旧云文件清理失败，请查看后端日志"
            );
        }

        if (retainedFiles > 0) {
            return Result.success("剧集资料已更新，仍被其他内容引用的旧文件已保留");
        }

        return Result.success();
    }


    /**
     * 删除单集，之后清理不再被其他数据引用的本项目云文件。
     */
    @Override
    public Result<String> deleteEpisode(Long animeId, Long episodeId) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String username = (String) claims.get("username");
        User currentUser = userMapper.findByUserName(username);

        if (currentUser == null || !"admin".equals(currentUser.getRole())) {
            return Result.error("用户没有权限删除剧集");
        }

        AnimeEpisode episode =
                animeMapper.findEpisodeForUpdate(animeId, episodeId);

        if (episode == null) {
            return Result.error("剧集不存在");
        }

        // 先删除数据库记录，后面的引用检查才会反映剩余内容
        int deletedRows = animeMapper.deleteEpisode(animeId, episodeId);

        if (deletedRows != 1) {
            return Result.error("剧集删除失败");
        }

        int failedFiles = 0;
        int retainedFiles = 0;

        String imageUrl = episode.getEpisodeImage();

        if (imageUrl != null) {
            try {
                if (animeMapper.countFileReferences(imageUrl) > 0) {
                    retainedFiles++;
                } else {
                    fileUploadService.deleteImage(imageUrl);
                }
            } catch (Exception e) {
                failedFiles++;
                log.error("清理剧集封面失败，文件地址：{}", imageUrl, e);
            }
        }

        String videoUrl = episode.getEpisodeVideo();

        if (videoUrl != null) {
            try {
                if (animeMapper.countFileReferences(videoUrl) > 0) {
                    retainedFiles++;
                } else {
                    fileUploadService.deleteVideo(videoUrl);
                }
            } catch (Exception e) {
                failedFiles++;
                log.error("清理剧集视频失败，文件地址：{}", videoUrl, e);
            }
        }

        if (failedFiles > 0) {
            return Result.success(
                    "剧集记录已删除，但有 "
                            + failedFiles
                            + " 个云文件清理失败，请查看后端日志"
            );
        }

        if (retainedFiles > 0) {
            return Result.success("剧集已删除，仍被其他内容引用的文件已保留");
        }

        return Result.success();
    }
}