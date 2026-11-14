package com.enterprise.service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * WO-10A：批量审批结果（逐条独立事务，允许部分成功）。
 */
@Data
public class ApprovalBatchResult {

    private Integer successCount = 0;

    private Integer failCount = 0;

    private List<Item> results = new ArrayList<>();

    public void addSuccess(Long taskId) {
        results.add(new Item(taskId, true, null));
        successCount++;
    }

    public void addFailure(Long taskId, String message) {
        results.add(new Item(taskId, false, message));
        failCount++;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {

        private Long taskId;

        private Boolean success;

        private String message;
    }
}
