package com.lightbot.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lightbot.handler.JsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("obs_anomaly_event")
@Schema(description = "可观测异常事件（Flink 主动监控产出）")
public class ObsAnomalyEvent {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String anomalyType;
    private String severity;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long sessionId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long traceId;

    private String requestId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long agentId;

    private String spanName;
    private BigDecimal metricValue;
    private BigDecimal baselineValue;
    private BigDecimal thresholdValue;

    @TableField(value = "detail", typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String detail;

    private String fingerprint;
    private String status;
    private String source;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    private LocalDateTime handleTime;
}
