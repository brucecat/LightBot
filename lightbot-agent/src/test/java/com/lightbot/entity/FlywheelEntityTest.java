package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 数据飞轮实体字段契约测试。
 * 保证三个实体具备回流/自动回归所需的字段与 @TableName 映射。
 */
class FlywheelEntityTest {

    private static Set<String> fieldNames(Class<?> clazz) {
        return Arrays.stream(clazz.getDeclaredFields()).map(Field::getName).collect(Collectors.toSet());
    }

    @Test
    void messageFeedback_shouldHaveSignalFields() {
        Set<String> fields = fieldNames(MessageFeedback.class);
        assertTrue(fields.containsAll(Arrays.asList(
                "signalType", "traceId", "requestId", "sessionId", "metadata")),
                "MessageFeedback 缺少隐式信号字段: " + fields);
        assertEquals("message_feedback", MessageFeedback.class.getAnnotation(TableName.class).value());
    }

    @Test
    void evalBadCase_shouldHaveFeedbackAndDatasetFields() {
        Set<String> fields = fieldNames(EvalBadCase.class);
        assertTrue(fields.containsAll(Arrays.asList(
                "feedbackId", "datasetId", "datasetItemId", "sourceType")),
                "EvalBadCase 缺少回流字段: " + fields);
    }

    @Test
    void evalAutoRun_shouldExistWithContractFields() throws Exception {
        Class<?> clazz = Class.forName("com.lightbot.entity.EvalAutoRun");
        Set<String> fields = fieldNames(clazz);
        assertTrue(fields.containsAll(Arrays.asList(
                "triggerType", "targetId", "targetVersion", "datasetId", "datasetVersion",
                "runId", "baselineRunId", "decision", "metrics", "status", "errorInfo")),
                "EvalAutoRun 缺少契约字段: " + fields);
        assertEquals("eval_auto_run", clazz.getAnnotation(TableName.class).value());
        assertNotNull(clazz.getDeclaredField("metrics").getAnnotation(TableField.class));
    }
}
