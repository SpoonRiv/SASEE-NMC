package org.sasee.nmc.model;

import java.util.List;
import java.util.Map;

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
        String volunteerNo,
        String phone,
        String role,
        String postName,
        String identityTag,
        String organization,
        List<String> managedGroups,
        List<Long> groupIds,
        List<String> menuPermissions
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
        String publishDate,
        String ownerName,
        Long ownerUserId,
        Long createdById,
        String summary
    ) {
    }

    public record TaskParticipant(
        Long userId,
        String userName,
        String division,
        boolean isPrimary
    ) {
    }

    public record Task(
        Long id,
        Long activityId,
        String taskName,
        String description,
        String taskType,
        String groupName,
        String assigneeName,
        String reviewerName,
        String status,
        String deadline,
        boolean needWorkHour,
        String priority,
        double performanceWeight,
        String archiveLink,
        String archiveTitle,
        String publicationStatus,
        List<TaskParticipant> participants,
        String reviewStage,
        String createdByName,
        String reopenReason,
        String updatedAt
    ) {
    }

    public record SubmissionReview(
        Long id,
        String stage,
        Long reviewerId,
        String reviewerName,
        String decision,
        String comment,
        String reviewedAt
    ) {
    }

    public record Submission(
        Long id,
        Long taskId,
        String submitterName,
        String type,
        String submittedAt,
        String status,
        String fileName,
        int versionNo,
        String link,
        String reviewStage,
        String reviewComment,
        String reviewedBy,
        String counselorDecision,
        String counselorComment,
        String counselorReviewedBy,
        String counselorReviewedAt,
        List<SubmissionReview> reviews
    ) {
    }

    public record CalendarEntry(
        Long id,
        Long taskId,
        Long activityId,
        String publishDate,
        String activityTitle,
        String taskName,
        String groupName,
        String ownerName,
        String assigneeName,
        String status,
        String planStatus,
        String publishedBy,
        String publishedByRole,
        String updatedBy,
        String updatedAt
    ) {
    }

    public record WorkHour(
        Long id,
        Long taskId,
        Long userId,
        String userName,
        String userStudentNo,
        String userVolunteerNo,
        String userOrganization,
        String userPostName,
        double hours,
        String workDate,
        String reviewStatus,
        String reviewComment,
        String description,
        Long editedById,
        String editedBy,
        String editorStudentNo,
        String editorVolunteerNo,
        String editorOrganization,
        String editorPostName,
        String editReason,
        double creditedHours,
        double editorCreditedHours
    ) {
    }

    public record WorkHourAppeal(
        Long id,
        Long workHourId,
        Long taskId,
        Long applicantId,
        String applicantName,
        double originalHours,
        double requestedHours,
        String reason,
        String status,
        String reviewComment,
        String reviewedBy,
        String createdAt,
        String reviewedAt
    ) {
    }

    public record Notification(
        Long id,
        Long userId,
        Long taskId,
        String type,
        String title,
        String message,
        boolean read,
        String createdAt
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
        List<RoleMatrixRow> roleMatrix,
        List<RolePermission> rolePermissions
    ) {
    }

    public record PersonnelImportResult(
        int importedCount,
        int insertedCount,
        int updatedCount,
        int deactivatedCount,
        Map<String, Integer> roleCounts,
        List<String> groupNames,
        List<String> warnings
    ) {
    }

    public record RolePermission(String role, List<String> menuPermissions) {
    }

    public record RoleMatrixRow(String role, String post, String scope, String actions) {
    }

    public record BusinessMetrics(
        double completionRate,
        int overdueTasks,
        double effectiveHours,
        double resultPassRate,
        double archiveRate
    ) {
    }

    public record PerformanceItem(
        Long userId,
        String userName,
        double effectiveHours,
        double weightedPerformance,
        int taskCount
    ) {
    }

    public record ReportsPayload(
        List<ReportItem> taskStatusBoard,
        List<ReportItem> groupWorkload,
        BusinessMetrics businessMetrics,
        List<PerformanceItem> performanceItems
    ) {
    }

    public record BootstrapPayload(
        UserSummary currentUser,
        List<UserSummary> users,
        List<Activity> activities,
        List<CalendarEntry> calendarEntries,
        List<Task> tasks,
        List<Submission> submissions,
        List<WorkHour> workHours,
        List<WorkHourAppeal> workHourAppeals,
        List<WorkGroup> workGroups,
        List<WorkflowState> workflowStates,
        DashboardOverview dashboard,
        OrganizationPayload organization,
        ReportsPayload reports,
        List<Notification> notifications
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

    public record PublishTaskResult(Task task, CalendarEntry calendarEntry) {
    }

    public record CreateCalendarPlanResult(CalendarEntry calendarEntry, Long activityId) {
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
