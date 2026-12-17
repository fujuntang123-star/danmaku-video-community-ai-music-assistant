package com.ligg.service.ai;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PromptVersionService {

    private static final String PROMPT_NAME = "music_answer";

    private final JdbcTemplate jdbcTemplate;

    public PromptVersionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String, Object>> listVersions() {
        // 最新版本排在前面。管理页根据状态显示当前版本和可发布的草稿。
        return jdbcTemplate.queryForList("""
                SELECT version, template_text AS templateText, status
                FROM prompt_version
                WHERE name = ? AND status <> 'deleted'
                ORDER BY version DESC
                """, PROMPT_NAME);
    }

    @Transactional
    public int createDraft(String templateText) {
        String template = validatedTemplate(templateText);

        lockPromptVersions();

        // 在锁内读取最新版本，避免两个请求同时分配同一个版本号。
        Integer latestVersion = jdbcTemplate.queryForObject("""
                SELECT version
                FROM prompt_version
                WHERE name = ?
                ORDER BY version DESC
                LIMIT 1
                FOR UPDATE
                """, Integer.class, PROMPT_NAME);
        int nextVersion = latestVersion + 1;

        jdbcTemplate.update("""
                INSERT INTO prompt_version (name, version, template_text, status)
                VALUES (?, ?, ?, 'draft')
                """, PROMPT_NAME, nextVersion, template);
        return nextVersion;
    }

    @Transactional
    public void publish(int version) {
        lockPromptVersions();
        requireNoRollout();

        String status = requireVersionStatus(version);
        if ("published".equals(status)) {
            // 重复发布当前版本时直接返回。
            return;
        }
        if (!"draft".equals(status) && !"inactive".equals(status)) {
            throw new IllegalArgumentException("只有草稿或已停用版本可以发布");
        }
        activateVersion(version, status);
    }

    @Transactional
    public void rollback(int version) {
        lockPromptVersions();
        requireNoRollout();

        // 在同一个事务中读取当前生效版本、校验目标并完成切换。
        List<Integer> activeVersions = jdbcTemplate.queryForList("""
                SELECT version
                FROM prompt_version
                WHERE active_name = ?
                FOR UPDATE
                """, Integer.class, PROMPT_NAME);

        if (activeVersions.isEmpty() || version >= activeVersions.get(0)) {
            throw new IllegalArgumentException("只能回滚到比当前版本更早的已发布版本");
        }
        if (!"inactive".equals(requireVersionStatus(version))) {
            throw new IllegalArgumentException("只能回滚到已停用的历史版本");
        }

        activateVersion(version, "inactive");
    }
    public Map<String, Object> readRollout() {
        var rows = jdbcTemplate.queryForList("""
                SELECT candidate_version AS candidateVersion, traffic_percent AS trafficPercent
                FROM prompt_rollout
                WHERE name = ?
                """, PROMPT_NAME);
        if (rows.isEmpty()) {
            return Map.of("enabled", false, "trafficPercent", 0);
        }
        var row = new java.util.LinkedHashMap<>(rows.get(0));
        row.put("enabled", true);
        return row;
    }

    @Transactional
    public Map<String, Object> startRollout(int version, int percent) {
        validateTrafficPercent(percent);
        lockPromptVersions();
        requireNoRollout();
        String status = requireVersionStatus(version);
        if (!"draft".equals(status) && !"inactive".equals(status)) {
            throw new IllegalArgumentException("请选择草稿或已停用版本作为候选");
        }
        Integer baselineCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM prompt_version WHERE active_name = ?
                """, Integer.class, PROMPT_NAME);
        if (baselineCount == null || baselineCount == 0) {
            throw new IllegalArgumentException("请先发布一个基线版本");
        }
        jdbcTemplate.update("""
                INSERT INTO prompt_rollout (name, candidate_version, traffic_percent)
                VALUES (?, ?, ?)
                """, PROMPT_NAME, version, percent);
        return readRollout();
    }

    @Transactional
    public Map<String, Object> changeRolloutPercent(int percent) {
        validateTrafficPercent(percent);
        lockPromptVersions();
        requireRolloutCandidate();
        jdbcTemplate.update("""
                UPDATE prompt_rollout SET traffic_percent = ? WHERE name = ?
                """, percent, PROMPT_NAME);
        return readRollout();
    }

    @Transactional
    public Map<String, Object> stopRollout() {
        lockPromptVersions();
        requireRolloutCandidate();
        jdbcTemplate.update("DELETE FROM prompt_rollout WHERE name = ?", PROMPT_NAME);
        return readRollout();
    }

    @Transactional
    public Map<String, Object> promoteRollout() {
        lockPromptVersions();
        int version = requireRolloutCandidate();
        String status = requireVersionStatus(version);
        if (!"draft".equals(status) && !"inactive".equals(status)) {
            throw new IllegalStateException("灰度候选状态异常");
        }
        activateVersion(version, status);
        jdbcTemplate.update("DELETE FROM prompt_rollout WHERE name = ?", PROMPT_NAME);
        return readRollout();
    }

    private int requireRolloutCandidate() {
        Object candidate = readRollout().get("candidateVersion");
        if (!(candidate instanceof Number version)) {
            throw new IllegalArgumentException("当前没有运行中的灰度发布");
        }
        return version.intValue();
    }

    private void requireNoRollout() {
        if (Boolean.TRUE.equals(readRollout().get("enabled"))) {
            throw new IllegalArgumentException("灰度发布进行中，请先停止灰度或全量发布");
        }
    }

    private void validateTrafficPercent(int percent) {
        if (percent < 1 || percent > 99) {
            throw new IllegalArgumentException("灰度比例须为 1～99 的整数");
        }
    }
    @Transactional
    public void updateDraft(int version, String templateText) {
        String template = validatedTemplate(templateText);
        lockPromptVersions();
        requireNotRolloutCandidate(version);
        int changed = jdbcTemplate.update("""
                UPDATE prompt_version SET template_text = ?
                WHERE name = ? AND version = ? AND status = 'draft'
                """, template, PROMPT_NAME, version);
        if (changed != 1) {
            throw new IllegalArgumentException("只允许编辑草稿版本");
        }
    }

    @Transactional
    public void deleteVersion(int version) {
        lockPromptVersions();
        requireNotRolloutCandidate(version);
        int changed = jdbcTemplate.update("""
                UPDATE prompt_version SET status = 'deleted', template_text = ''
                WHERE name = ? AND version = ? AND status IN ('draft', 'inactive')
                """, PROMPT_NAME, version);
        if (changed != 1) {
            throw new IllegalArgumentException("只允许删除草稿或已停用版本");
        }
    }

    @Transactional
    public void disable(int version) {
        lockPromptVersions();
        requireNoRollout();
        int changed = jdbcTemplate.update("""
                UPDATE prompt_version SET status = 'inactive'
                WHERE name = ? AND version = ? AND status = 'published'
                """, PROMPT_NAME, version);
        if (changed != 1) {
            throw new IllegalArgumentException("只有已发布版本可以停用");
        }
    }

    private void requireNotRolloutCandidate(int version) {
        Object value = readRollout().get("candidateVersion");
        if (value instanceof Number candidate && candidate.intValue() == version) {
            throw new IllegalArgumentException("该版本正在灰度，请先停止灰度再操作");
        }
    }

    private String validatedTemplate(String templateText) {
        String template = templateText == null ? "" : templateText.strip();
        if (template.length() < 20 || template.length() > 12000) {
            throw new IllegalArgumentException("提示词长度须在 20 到 12000 字符之间");
        }
        return template;
    }

    private String requireVersionStatus(int version) {
        List<String> statuses = jdbcTemplate.queryForList("""
                SELECT status
                FROM prompt_version
                WHERE name = ? AND version = ?
                FOR UPDATE
                """, String.class, PROMPT_NAME, version);

        if (statuses.isEmpty()) {
            throw new IllegalArgumentException("提示词版本不存在");
        }

        return statuses.get(0);
    }

    private void activateVersion(int version, String expectedStatus) {
        // 先停用当前版本，满足每种提示词最多有一个已发布版本的唯一约束。
        jdbcTemplate.update("""
                UPDATE prompt_version
                SET status = 'inactive'
                WHERE active_name = ?
                """, PROMPT_NAME);

        // 发布草稿时目标状态是 draft，恢复历史版本时是 inactive。
        int updated = jdbcTemplate.update("""
                UPDATE prompt_version
                SET status = 'published', published_at = CURRENT_TIMESTAMP
                WHERE name = ? AND version = ? AND status = ?
                """, PROMPT_NAME, version, expectedStatus);
        if (updated != 1) {
            // 抛出异常后，事务会恢复原来的发布状态。
            throw new IllegalStateException("提示词版本切换失败");
        }
    }


    private void lockPromptVersions() {
        // 两种写操作都先锁住已入库的 v1，让同一组版本的修改按顺序执行。
        List<Long> baselineIds = jdbcTemplate.queryForList("""
                SELECT id
                FROM prompt_version
                WHERE name = ? AND version = 1
                FOR UPDATE
                """, Long.class, PROMPT_NAME);
        if (baselineIds.isEmpty()) {
            throw new IllegalStateException("请先初始化音乐提示词 v1");
        }
    }
}