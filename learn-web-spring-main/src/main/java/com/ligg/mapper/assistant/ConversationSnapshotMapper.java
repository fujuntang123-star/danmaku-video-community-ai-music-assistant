package com.ligg.mapper.assistant;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;
import java.util.Map;

@Mapper
public interface ConversationSnapshotMapper {

    // 只列出有消息的会话，供管理员选择。
    @Select("""
            SELECT c.id, c.title
            FROM music_assistant_conversation c
            WHERE EXISTS (
                SELECT 1
                FROM music_assistant_message m
                WHERE m.conversation_id = c.id
            )
            ORDER BY c.updated_at DESC, c.id DESC
            LIMIT 50
            """)
    List<Map<String, Object>> listConversations();

    // 创建快照的事务中，防止源会话在写入快照前被删除。
    @Select("""
            SELECT id, user_id AS userId, title
            FROM music_assistant_conversation
            WHERE id = #{id}
            FOR SHARE
            """)
    Map<String, Object> findSource(@Param("id") long id);

    @Select("""
            SELECT id, role, content, song_refs AS songRefs,
                   trace_id AS traceId, created_at AS createdAt
            FROM music_assistant_message
            WHERE conversation_id = #{id}
            ORDER BY id ASC
            """)
    List<Map<String, Object>> findSourceMessages(@Param("id") long id);

    // 插入后，MyBatis 会把数据库生成的快照编号回填到 row 的 id。
    @Insert("""
            INSERT INTO music_assistant_snapshot (
                source_conversation_id, source_user_id, title,
                message_count, snapshot_json, checksum
            ) VALUES (
                #{conversationId}, #{userId}, #{title},
                #{messageCount}, #{snapshotJson}, #{checksum}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertSnapshot(Map<String, Object> row);

    @Select("""
            SELECT id, source_conversation_id AS sourceConversationId,
                   title, message_count AS messageCount, created_at AS createdAt
            FROM music_assistant_snapshot
            ORDER BY id DESC
            LIMIT 50
            """)
    List<Map<String, Object>> listSnapshots();

    @Select("""
            SELECT snapshot_json AS snapshotJson, checksum,
                   source_user_id AS sourceUserId
            FROM music_assistant_snapshot
            WHERE id = #{id}
            """)
    Map<String, Object> findSnapshotPayload(@Param("id") long id);

    @Insert("""
            INSERT INTO music_assistant_replay_run (
                snapshot_id, trace_id, prompt_version, replay_answer
            ) VALUES (
                #{snapshotId}, #{traceId}, #{promptVersion,jdbcType=VARCHAR}, #{answer}
            )
            """)
    int insertReplayRun(
            @Param("snapshotId") long snapshotId,
            @Param("traceId") String traceId,
            @Param("promptVersion") String promptVersion,
            @Param("answer") String answer
    );
    @Select("""
            SELECT id, trace_id AS traceId, prompt_version AS promptVersion,
                   replay_answer AS replayAnswer, created_at AS createdAt
            FROM music_assistant_replay_run
            WHERE snapshot_id = #{snapshotId}
            ORDER BY id DESC
            LIMIT 20
            """)
    List<Map<String, Object>> listReplayRuns(@Param("snapshotId") long snapshotId);

    @Insert("""
            INSERT INTO music_assistant_replay_experiment
                (snapshot_id, name, status, total_runs, runs_json)
            VALUES (#{snapshotId}, #{name}, 'running', #{totalRuns}, '[]')
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertExperiment(Map<String, Object> row);

    @Update("""
            UPDATE music_assistant_replay_experiment
            SET status = #{status}, finished_runs = #{finishedRuns}, runs_json = #{runs}
            WHERE id = #{id} AND status = 'running'
            """)
    int updateExperiment(@Param("id") long id, @Param("status") String status,
                         @Param("finishedRuns") int finishedRuns, @Param("runs") String runs);

    @Update("""
            UPDATE music_assistant_replay_experiment
            SET status = 'interrupted' WHERE status = 'running'
            """)
    void interruptUnfinishedExperiments();

    @Select("""
            SELECT id, name, status, total_runs AS totalRuns,
                   finished_runs AS finishedRuns, created_at AS createdAt
            FROM music_assistant_replay_experiment
            WHERE snapshot_id = #{snapshotId}
            ORDER BY id DESC LIMIT 30
            """)
    List<Map<String, Object>> listExperiments(@Param("snapshotId") long snapshotId);

    @Select("""
            SELECT id, snapshot_id AS snapshotId, name, status, total_runs AS totalRuns,
                   finished_runs AS finishedRuns, created_at AS createdAt, runs_json AS runsJson
            FROM music_assistant_replay_experiment
            WHERE snapshot_id = #{snapshotId} AND id = #{id}
            """)
    Map<String, Object> findExperiment(@Param("snapshotId") long snapshotId, @Param("id") long id);
}