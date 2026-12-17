package com.ligg.service.assistant;

import com.ligg.mapper.assistant.AgentTaskPlanMapper;
import com.ligg.pojo.assistant.AgentTaskPlan;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
// 用正则从用户明确指定的歌单名称中提取名称。
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
// 调用 8082 的内部歌单执行接口。
import com.ligg.service.assistant.PlaylistExecutionClient;
/**
 * 创建并保存等待用户确认的音乐助手任务。
 */
@Service
public class AgentTaskPlanService {

    /** 用户确认任务的有效时间为 30 分钟。 */
    private static final long CONFIRMATION_TTL_MINUTES = 30;
    private static final Pattern FAVORITE_REQUEST = Pattern.compile(
            "(?:请)?(收藏|取消收藏)《([^《》\\r\\n]{1,100})》[。！!]?"
    );
    private static final Pattern DELETE_PLAYLIST_REQUEST = Pattern.compile(
            "(?:请)?删除歌单「([^「」\\r\\n]{1,80})」[。！!]?"
    );
    private static final Pattern RENAME_PLAYLIST_REQUEST = Pattern.compile(
            "(?:请)?把歌单「([^「」\\r\\n]{1,80})」重命名为「([^「」\\r\\n]{1,80})」[。！!]?"
    );
    private static final Pattern ADD_TO_PLAYLIST_REQUEST = Pattern.compile(
            "(?:请)?把《([^《》\\r\\n]{1,100})》加入歌单「([^「」\\r\\n]{1,80})」[。！!]?"
    );
    private static final Pattern REMOVE_FROM_PLAYLIST_REQUEST = Pattern.compile(
            "(?:请)?把《([^《》\\r\\n]{1,100})》从歌单「([^「」\\r\\n]{1,80})」移除[。！!]?"
    );
    // 同时匹配“创建歌单‘名称’”和“创建‘名称’的歌单”两种写法。
    private static final Pattern QUOTED_PLAYLIST_NAME = Pattern.compile(
            "(?:歌单\\s*[“\"「『]([^”\"」』]{1,80})[”\"」』]"
                    + "|[“\"「『]([^”\"」』]{1,80})[”\"」』](?:的)?歌单)"
    );
    /** 调用 8082 执行已经确认的歌单写入。 */
    private final PlaylistExecutionClient playlistExecutionClient;
    // 匹配“创建一个名为名称的歌单”这类没有引号的名称写法。
    private static final Pattern NAMED_PLAYLIST_NAME = Pattern.compile(
            "(?:名为|叫做|命名为)([^，。！？\\s]{1,80})(?:的)?歌单"
    );
    private final AgentTaskPlanMapper taskPlanMapper;

    public AgentTaskPlanService(
            AgentTaskPlanMapper taskPlanMapper,
            PlaylistExecutionClient playlistExecutionClient
    ) {
        this.taskPlanMapper = taskPlanMapper;
        this.playlistExecutionClient = playlistExecutionClient;
    }


    /**
     * 用户明确要求创建歌单且 Agent 返回了歌曲时，保存待确认计划。
     *
     * 本方法只写入任务计划和歌曲 ID 清单，不创建真实歌单，
     * 真实操作要等用户之后确认任务时再执行。
     */
    /**
     * 用户明确要求创建歌单且 Agent 返回了歌曲时，保存待确认计划。
     *
     * 整个方法处于事务中，确保任务主记录和歌曲明细要么全部写入，
     * 要么在任一写入失败时一起回滚。
     */
    @Transactional
    public AgentTaskPlan createPlaylistPlanIfRequested(
            Long userId,
            Long conversationId,
            Long assistantMessageId,
            String userMessage,
            String assistantAnswer,
            List<Integer> audioIds
    ) {
        String request = userMessage == null ? "" : userMessage.trim();
        Matcher renameRequest = RENAME_PLAYLIST_REQUEST.matcher(request);
        Matcher favoriteRequest = FAVORITE_REQUEST.matcher(request);
        if (favoriteRequest.matches()) {
            return createFavoritePlan(
                    userId, conversationId, assistantMessageId,
                    favoriteRequest.group(2).strip(), "收藏".equals(favoriteRequest.group(1))
            );
        }
        Matcher deleteRequest = DELETE_PLAYLIST_REQUEST.matcher(request);
        if (deleteRequest.matches()) {
            return createDeletePlaylistPlan(
                    userId, conversationId, assistantMessageId, deleteRequest.group(1).strip()
            );
        }
        if (renameRequest.matches()) {
            return createRenamePlaylistPlan(
                    userId, conversationId, assistantMessageId,
                    renameRequest.group(1).strip(), renameRequest.group(2).strip()
            );
        }
        Matcher removeRequest = REMOVE_FROM_PLAYLIST_REQUEST.matcher(request);


        if (removeRequest.matches()) {
            return createExistingPlaylistPlan(
                    userId, conversationId, assistantMessageId,
                    removeRequest.group(1).strip(), removeRequest.group(2).strip(),
                    "remove_from_playlist"
            );
        }

        Matcher addRequest = ADD_TO_PLAYLIST_REQUEST.matcher(request);
        if (addRequest.matches()) {
            return createExistingPlaylistPlan(
                    userId, conversationId, assistantMessageId,
                    addRequest.group(1).strip(), addRequest.group(2).strip(),
                    "add_to_playlist"
            );
        }
        String answer = assistantAnswer == null ? "" : assistantAnswer;
        boolean hasUnresolvedSongs = List.of(
                "还需要再查",
                "还要再查",
                "需要再查",
                "还没有确认",
                "尚未找到",
                "未找到",
                "没有找到",
                "再核对"
        ).stream().anyMatch(answer::contains);

        if (hasUnresolvedSongs) {
            return null;
        }
        // 询问创建方法或教程不代表用户要求实际创建，因此不生成任务。
        boolean asksHowToCreate = request.contains("怎么")
                || request.contains("如何")
                || request.contains("教程");

        // 只有请求中明确包含歌单和创建动词时，才认为用户提出了创建操作。
        boolean requestsCreation = request.contains("歌单")
                && (request.contains("创建")
                || request.contains("新建")
                || request.contains("建一个")
                || request.contains("建个")
                || request.contains("生成"));

        // 没有明确创建意图或 Agent 没有返回歌曲时，不生成空计划。
        if (!requestsCreation || asksHowToCreate
                || audioIds == null || audioIds.isEmpty()) {
            return null;
        }

        String playlistName = extractPlaylistName(request);
        AgentTaskPlan plan = new AgentTaskPlan();

        // 任务所有者、会话和助手消息 ID 都由后端调用链提供。
        plan.setUserId(userId);
        plan.setConversationId(conversationId);
        plan.setAssistantMessageId(assistantMessageId);

        // actionType 供后续确认接口判断应执行的操作。
        plan.setActionType("create_playlist");
        plan.setPlaylistName(playlistName);
        plan.setTitle(
                "创建歌单“" + playlistName + "”并加入 "
                        + audioIds.size() + " 首歌曲"
        );

        // 交给已有事务方法写入计划与歌曲清单，状态会设为 pending。
        return createPendingPlan(plan, audioIds);
    }

    /**
     * 提取用户指定的歌单名称。
     *
     * 用户没有提供可识别的名称时使用默认名称，
     * 避免把整句聊天内容误当成歌单名称。
     */
    private String extractPlaylistName(String request) {
        Matcher quotedName = QUOTED_PLAYLIST_NAME.matcher(request);
        if (quotedName.find()) {
            // 两种歌单名称写法分别对应第一个或第二个捕获组。
            String name = quotedName.group(1) != null
                    ? quotedName.group(1)
                    : quotedName.group(2);
            return name.trim();
        }

        Matcher namedName = NAMED_PLAYLIST_NAME.matcher(request);
        if (namedName.find()) {
            return namedName.group(1).trim();
        }

        return "AI 推荐歌单";
    }

    /**
     * 确认并执行一条创建歌单任务。
     *
     * 任务归属、确认令牌、pending 状态和有效期都由数据库条件更新校验。
     * 成功认领后才会请求 8082 创建真实歌单。
     */
    public AgentTaskPlan confirmPlaylistTask(
            Long taskId,
            Long userId,
            String confirmationToken
    ) {
        if (taskId == null || userId == null
                || confirmationToken == null
                || confirmationToken.isBlank()) {
            throw new IllegalArgumentException("任务确认信息不完整");
        }

        // 先按任务 ID 和当前登录用户 ID 查询，阻止跨用户访问。
        AgentTaskPlan plan = taskPlanMapper.findOwned(taskId, userId);
        if (plan == null) {
            throw new IllegalArgumentException("任务不存在或无权执行");
        }

        // 已经成功的重复确认只返回原结果，不再次请求创建歌单。
        if ("succeeded".equals(plan.getStatus())) {
            return plan;
        }
        boolean renamePlaylist = "rename_playlist".equals(plan.getActionType());
        boolean deletePlaylist = "delete_playlist".equals(plan.getActionType());
        boolean addToPlaylist = "add_to_playlist".equals(plan.getActionType());
        boolean removeFromPlaylist = "remove_from_playlist".equals(plan.getActionType());
        boolean favorite = "favorite_songs".equals(plan.getActionType());
        boolean unfavorite = "unfavorite_songs".equals(plan.getActionType());
        boolean requiresSongs = !(renamePlaylist || deletePlaylist);

        if (requiresSongs && !favorite && !unfavorite
                && !addToPlaylist && !removeFromPlaylist
                && !"create_playlist".equals(plan.getActionType())) {
            throw new IllegalStateException("当前任务类型暂不支持执行");
        }

        // 数据库同时检查令牌、pending 状态及有效期，并原子认领任务。
        int claimed = taskPlanMapper.claimPendingPlan(
                taskId,
                userId,
                confirmationToken.trim()
        );

        if (claimed != 1) {
            AgentTaskPlan latest = taskPlanMapper.findOwned(taskId, userId);

            if (latest == null) {
                throw new IllegalArgumentException("任务不存在或无权执行");
            }

            if ("succeeded".equals(latest.getStatus())) {
                return latest;
            }

            throw new IllegalStateException(
                    "任务已过期、已处理或确认信息无效，请刷新任务状态"
            );
        }

        // 歌曲 ID 来自已经保存并归属该任务的明细表，不从确认请求读取。
        List<Integer> audioIds =
                requiresSongs ? taskPlanMapper.findSongIdsByTaskId(taskId) : List.of();

        if (requiresSongs && (audioIds == null || audioIds.isEmpty())) {
            taskPlanMapper.markFailed(
                    taskId,
                    userId,
                    "EMPTY_SONG_LIST",
                    "任务中没有可操作的歌曲"
            );
            throw new IllegalStateException("任务中没有可操作的歌曲");
        }

        Integer playlistId;
        String resultMessage;
        try {
            if (favorite || unfavorite) {
                int changed = playlistExecutionClient.updateFavorites(userId, audioIds, favorite);
                playlistId = null;
                if (favorite) {
                    resultMessage = changed == 0 ? "歌曲已收藏" : "已收藏 " + changed + " 首歌曲";
                } else {
                    resultMessage = changed == 0 ? "歌曲当前未收藏" : "已取消收藏 " + changed + " 首歌曲";
                }
            } else if (deletePlaylist) {
                playlistExecutionClient.deletePlaylist(
                        userId, plan.getTargetPlaylistId(), plan.getPlaylistName()
                );
                playlistId = null;
                resultMessage = "已删除歌单「" + plan.getPlaylistName() + "」";
            } else if (renamePlaylist) {
                playlistId = plan.getTargetPlaylistId();
                boolean renamed = playlistExecutionClient.renamePlaylist(
                        userId, playlistId, plan.getPlaylistName()
                );
                resultMessage = renamed
                        ? "歌单已重命名为「" + plan.getPlaylistName() + "」"
                        : "歌单名称已是「" + plan.getPlaylistName() + "」";
            } else if (removeFromPlaylist) {
                playlistId = plan.getTargetPlaylistId();
                int removedCount = playlistExecutionClient.removeSongsFromPlaylist(
                        userId, playlistId, audioIds
                );
                resultMessage = removedCount == 0
                        ? "所选歌曲已不在歌单“" + plan.getPlaylistName() + "”中"
                        : "已从歌单“" + plan.getPlaylistName() + "”移除 " + removedCount + " 首歌曲";
            } else if (addToPlaylist) {
                playlistId = plan.getTargetPlaylistId();
                int addedCount = playlistExecutionClient.addSongsToPlaylist(
                        userId, playlistId, audioIds
                );
                resultMessage = addedCount == 0
                        ? "所选歌曲已在歌单“" + plan.getPlaylistName() + "”中"
                        : "已向歌单“" + plan.getPlaylistName() + "”加入 "
                        + addedCount + " 首歌曲";
            } else {
                playlistId = playlistExecutionClient.createPlaylist(
                        userId, plan.getPlaylistName(), audioIds
                );
                resultMessage = "歌单“" + plan.getPlaylistName() + "”已创建并加入 "
                        + audioIds.size() + " 首歌曲";
            }
        } catch (PlaylistExecutionClient.ConnectionUnavailableException exception) {
            if (taskPlanMapper.markFailed(
                    taskId, userId, "EXECUTION_CONNECTION_FAILED", exception.getMessage()
            ) != 1) {
                throw new IllegalStateException("任务状态已变化，请刷新后查看", exception);
            }
            throw exception;
        } catch (RuntimeException exception) {
            String failureMessage = switch (plan.getActionType()) {
                case "remove_from_playlist" -> "移除歌曲失败";
                case "add_to_playlist" -> "加入歌曲失败";
                case "rename_playlist" -> "重命名歌单失败";
                case "favorite_songs" -> "收藏歌曲失败";
                case "unfavorite_songs" -> "取消收藏失败";
                case "delete_playlist" -> "删除歌单失败";
                default -> "创建歌单失败";
            };
            taskPlanMapper.markFailed(
                    taskId, userId, "PLAYLIST_EXECUTION_FAILED",
                    failureMessage + "，请刷新任务状态"
            );
            throw new IllegalStateException(failureMessage, exception);
        }

        if (taskPlanMapper.markSucceeded(
                taskId, userId, playlistId, resultMessage
        ) != 1) {
            throw new IllegalStateException("歌单操作已执行，但任务结果保存失败");
        }

        return taskPlanMapper.findOwned(taskId, userId);
    }
    /**
     * 保存待确认任务及其歌曲清单。
     *
     * 任务和歌曲明细在同一事务中写入，避免留下只有主记录、
     * 却没有歌曲清单的不完整任务。
     */
    @Transactional
    public AgentTaskPlan createPendingPlan(
            AgentTaskPlan plan,
            List<Integer> requestedAudioIds
    ) {
        if (plan == null) {
            throw new IllegalArgumentException("任务内容不能为空");
        }

        if (plan.getUserId() == null || plan.getUserId() < 1
                || plan.getConversationId() == null
                || plan.getAssistantMessageId() == null) {
            throw new IllegalArgumentException("任务缺少用户、会话或消息信息");
        }

        if (plan.getActionType() == null || plan.getActionType().isBlank()
                || plan.getTitle() == null || plan.getTitle().isBlank()) {
            throw new IllegalArgumentException("任务操作类型和说明不能为空");
        }

        /*
         * 保留歌曲首次出现的顺序，同时去掉重复 ID，
         * 避免触发 agent_task_plan_song 的唯一键约束。
         */
        LinkedHashSet<Integer> uniqueAudioIds = new LinkedHashSet<>();
        if (requestedAudioIds != null) {
            for (Integer audioId : requestedAudioIds) {
                if (audioId == null || audioId < 1) {
                    throw new IllegalArgumentException("歌曲 ID 必须是正整数");
                }
                uniqueAudioIds.add(audioId);
            }
        }

        if (uniqueAudioIds.isEmpty()
                && !"rename_playlist".equals(plan.getActionType())
                && !"delete_playlist".equals(plan.getActionType())) {
            throw new IllegalArgumentException("任务至少需要一首歌曲");
        }

        /*
         * 每个任务生成独立的确认令牌。
         * 令牌不会从浏览器提供，后续确认时由服务端校验。
         */
        plan.setConfirmationToken(
                UUID.randomUUID().toString().replace("-", "")
        );
        plan.setStatus("pending");
        plan.setExpiresAt(
                LocalDateTime.now().plusMinutes(CONFIRMATION_TTL_MINUTES)
        );

        if (plan.getPlaylistName() == null) {
            plan.setPlaylistName("");
        }

        int inserted = taskPlanMapper.insert(plan);
        if (inserted != 1 || plan.getId() == null) {
            throw new IllegalStateException("保存待确认任务失败");
        }

        int sortOrder = 0;
        for (Integer audioId : uniqueAudioIds) {
            int songInserted = taskPlanMapper.insertSong(
                    plan.getId(),
                    audioId,
                    sortOrder++
            );

            if (songInserted != 1) {
                throw new IllegalStateException("保存任务歌曲清单失败");
            }
        }

        return plan;
    }

    private AgentTaskPlan createExistingPlaylistPlan(
            Long userId,
            Long conversationId,
            Long assistantMessageId,
            String songName,
            String playlistName,
            String actionType
    ) {
        if (songName.isBlank() || playlistName.isBlank()
                || songName.length() > 100 || playlistName.length() > 80) {
            return null;
        }

        PlaylistExecutionClient.AddTarget target =
                playlistExecutionClient.resolveAddTarget(userId, playlistName, songName);
        if (target == null) {
            return null;
        }

        AgentTaskPlan plan = new AgentTaskPlan();
        plan.setUserId(userId);
        plan.setConversationId(conversationId);
        plan.setAssistantMessageId(assistantMessageId);
        plan.setActionType(actionType);
        plan.setPlaylistName(playlistName);
        plan.setTargetPlaylistId(target.playlistId());
        plan.setTitle("remove_from_playlist".equals(actionType)
                ? "将《" + songName + "》从歌单「" + playlistName + "」移除"
                : "将《" + songName + "》加入歌单「" + playlistName + "」");

        return createPendingPlan(plan, List.of(target.audioId()));
    }
    public List<Map<String, Object>> listRecentTasks(Long userId, String status) {
        return taskPlanMapper.listRecentOwnedTasks(userId, status);
    }
    public record ReopenedTask(String confirmationToken, long remainingMs) {}

    public static long remainingConfirmationMillis(LocalDateTime expiresAt) {
        return Math.max(0, Duration.between(LocalDateTime.now(), expiresAt).toMillis());
    }

    public ReopenedTask reopenFailedTask(Long taskId, Long userId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(CONFIRMATION_TTL_MINUTES);
        if (taskPlanMapper.reopenFailedPlan(taskId, userId, token, expiresAt) != 1) {
            throw new IllegalStateException("任务当前无法重试，请刷新后查看");
        }
        return new ReopenedTask(token, remainingConfirmationMillis(expiresAt));
    }
    public void cancelPendingTask(Long taskId, Long userId) {
        if (taskPlanMapper.cancelPendingPlan(taskId, userId) == 1) {
            return;
        }

        AgentTaskPlan plan = taskPlanMapper.findOwned(taskId, userId);
        if (plan == null) {
            throw new IllegalArgumentException("任务不存在或无权取消");
        }
        if ("cancelled".equals(plan.getStatus())) {
            return;
        }

        throw new IllegalStateException("任务已过期或已处理，请刷新任务状态");
    }
    private AgentTaskPlan createFavoritePlan(
            Long userId, Long conversationId, Long assistantMessageId,
            String songName, boolean favorite
    ) {
        if (songName.isBlank() || songName.length() > 100) {
            return null;
        }

        Integer audioId = playlistExecutionClient.resolveSongId(songName);
        if (audioId == null) {
            return null;
        }

        AgentTaskPlan plan = new AgentTaskPlan();
        plan.setUserId(userId);
        plan.setConversationId(conversationId);
        plan.setAssistantMessageId(assistantMessageId);
        plan.setActionType(favorite ? "favorite_songs" : "unfavorite_songs");
        plan.setTitle((favorite ? "收藏" : "取消收藏") + "《" + songName + "》");

        return createPendingPlan(plan, List.of(audioId));
    }
    private AgentTaskPlan createDeletePlaylistPlan(
            Long userId, Long conversationId, Long assistantMessageId, String playlistName
    ) {
        if (playlistName.isBlank() || playlistName.length() > 80) {
            return null;
        }

        Integer playlistId = playlistExecutionClient.resolveOwnedPlaylistId(userId, playlistName);
        if (playlistId == null) {
            return null;
        }

        AgentTaskPlan plan = new AgentTaskPlan();
        plan.setUserId(userId);
        plan.setConversationId(conversationId);
        plan.setAssistantMessageId(assistantMessageId);
        plan.setActionType("delete_playlist");
        plan.setTargetPlaylistId(playlistId);
        plan.setPlaylistName(playlistName);
        plan.setTitle("删除歌单「" + playlistName + "」");
        return createPendingPlan(plan, List.of());
    }
    private AgentTaskPlan createRenamePlaylistPlan(
            Long userId, Long conversationId, Long assistantMessageId,
            String oldName, String newName
    ) {
        if (oldName.isBlank() || newName.isBlank()
                || oldName.length() > 80 || newName.length() > 80
                || oldName.equals(newName)) {
            return null;
        }

        Integer playlistId = playlistExecutionClient.resolveOwnedPlaylistId(userId, oldName);
        if (playlistId == null) {
            return null;
        }

        AgentTaskPlan plan = new AgentTaskPlan();
        plan.setUserId(userId);
        plan.setConversationId(conversationId);
        plan.setAssistantMessageId(assistantMessageId);
        plan.setActionType("rename_playlist");
        plan.setTargetPlaylistId(playlistId);
        plan.setPlaylistName(newName);
        plan.setTitle("将歌单「" + oldName + "」重命名为「" + newName + "」");

        return createPendingPlan(plan, List.of());
    }
}