package com.trae.mediacenter.model;

import java.util.List;

public final class ApiModels {

    private ApiModels() {
    }

    public record DashboardMetric(String label, String value, String trend) {
    }

    public record ReportItem(String label, int value) {
    }

    public record UserSummary(
        Long id,
        String loginName,
        String name,
        String studentNo,
        String phone,
        String role,
        String postName,
        String identityTag,
        String organization,
        List<String> managedGroups,
        List<Long> groupIds
    ) {
    }

    public record WorkGroup(
        Long id,
        String name,
        String organization,
        List<String> managerNames,
        String leaderName,
        int memberCount
    ) {
    }

    public record OrganizationSummary(
        String name,
        String description,
        List<String> departments
    ) {
    }

    public record Activity(
        Long id,
        String title,
        String organization,
        String columnName,
        String status,
        String plannedPublishTime,
        String actualPublishTime,
        String ownerName,
        String summary
    ) {
    }

    public record Task(
        Long id,
        Long activityId,
        String taskName,
        String taskType,
        String groupName,
        String assigneeName,
        String reviewerName,
        String status,
        String deadline,
        boolean needWorkHour,
        String priority,
        String archiveLink,
        String archiveTitle
    ) {
    }

    public record CalendarEntry(
        Long id,
        String publishDate,
        String activityTitle,
        String taskName,
        String groupName,
        String ownerName,
        String assigneeName,
        String status,
        String publishedBy,
        String publishedByRole,
        String updatedBy,
        String updatedAt
    ) {
    }

    public record Submission(
        Long id,
        Long taskId,
        String submitterName,
        String type,
        String submittedAt,
        String status,
        String fileName
    ) {
    }

    public record WorkHour(
        Long id,
        Long taskId,
        String userName,
        double hours,
        String workDate,
        String reviewStatus,
        String reviewComment
    ) {
    }

    public record WorkflowState(String code, String desc) {
    }

    public record DashboardOverview(
        UserSummary currentUser,
        List<DashboardMetric> dashboardMetrics,
        List<Task> pendingTasks,
        List<WorkHour> pendingWorkHours,
        List<Submission> submissions,
        List<ReportItem> taskStatusBoard,
        List<ReportItem> groupWorkload
    ) {
    }

    public record OrganizationPayload(
        List<OrganizationSummary> organizations,
        List<WorkGroup> workGroups,
        List<RoleMatrixRow> roleMatrix
    ) {
    }

    public record RoleMatrixRow(String role, String post, String scope, String actions) {
    }

    public record ReportsPayload(List<ReportItem> taskStatusBoard, List<ReportItem> groupWorkload) {
    }

    public record BootstrapPayload(
        UserSummary currentUser,
        List<UserSummary> users,
        List<Activity> activities,
        List<CalendarEntry> calendarEntries,
        List<Task> tasks,
        List<Submission> submissions,
        List<WorkHour> workHours,
        List<WorkGroup> workGroups,
        List<WorkflowState> workflowStates,
        DashboardOverview dashboard,
        OrganizationPayload organization,
        ReportsPayload reports
    ) {
    }

    public record LoginRequest(String account, String password) {
    }

    public record LoginResponse(boolean success, String message, UserSummary user) {
    }

    public record TaskStatusUpdateRequest(String status) {
    }

    public record WorkHourReviewRequest(String status, String comment) {
    }

    public record CalendarEntryUpsertRequest(
        String publishDate,
        String activityTitle,
        String taskName,
        String groupName,
        String ownerName,
        String assigneeName,
        String status,
        String operatorName,
        String operatorRole
    ) {
    }

    public record ApiResponse<T>(boolean success, T data) {
        public static <T> ApiResponse<T> ok(T data) {
            return new ApiResponse<>(true, data);
        }

        public static <T> ApiResponse<T> fail(T data) {
            return new ApiResponse<>(false, data);
        }
    }

    public record IdResponse(Long id) {
    }
}
