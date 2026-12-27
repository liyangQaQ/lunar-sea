package com.lunarsea.playback.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record WatchProgressRequest(
        @NotNull(message = "播放位置不能为空")
        @Min(value = 0, message = "播放位置不能为负数")
        Integer positionSeconds,

        @NotNull(message = "视频时长不能为空")
        @Min(value = 0, message = "视频时长不能为负数")
        Integer durationSeconds
) {
}
