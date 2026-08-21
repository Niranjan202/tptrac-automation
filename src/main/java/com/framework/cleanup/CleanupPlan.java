package com.framework.cleanup;

import com.fasterxml.jackson.databind.JsonNode;
import com.framework.utils.TestDataReader;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The ordered set of cleanup tasks, loaded from {@code src/test/resources/db/cleanup-plan.json}.
 *
 * Keeping the plan in a data file rather than in code means adding a new entity to the
 * cleanup only takes a JSON entry — no recompile, and the foreign-key ordering is visible
 * in one place instead of scattered across page objects.
 */
public final class CleanupPlan {

    private static final String PLAN_FILE = "db/cleanup-plan.json";

    private CleanupPlan() {
    }

    /** Loads and validates the plan, returning tasks already sorted into execution order. */
    public static List<CleanupTask> load() {
        JsonNode root = TestDataReader.readFromClasspath(PLAN_FILE);
        JsonNode entities = root.get("entities");

        if (entities == null || !entities.isArray()) {
            throw new IllegalStateException(PLAN_FILE + " must contain an 'entities' array.");
        }

        List<CleanupTask> tasks = new ArrayList<>();
        for (JsonNode entity : entities) {
            if (entity.path("enabled").asBoolean(true)) {
                tasks.add(toTask(entity));
            }
        }

        tasks.sort(Comparator.comparingInt(CleanupTask::order));
        return applyOrderRange(tasks);
    }

    /**
     * Narrows the plan to one module's order band when {@code cleanup.orderRange} is set.
     *
     * Returns the plan unchanged when no range is configured, so the default remains "clean
     * everything" — a scoping switch must never quietly reduce cleanup on a normal run.
     */
    private static List<CleanupTask> applyOrderRange(List<CleanupTask> tasks) {
        String range = com.framework.utils.ConfigReader.getCleanupOrderRange();
        if (range == null || range.isBlank()) {
            return tasks;
        }

        String[] bounds = range.split("-", 2);
        if (bounds.length != 2) {
            throw new IllegalStateException(
                    "cleanup.orderRange must look like '40-57', got: " + range);
        }
        int from;
        int to;
        try {
            from = Integer.parseInt(bounds[0].trim());
            to = Integer.parseInt(bounds[1].trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "cleanup.orderRange must be two whole numbers, e.g. '40-57', got: " + range, e);
        }

        List<CleanupTask> scoped = tasks.stream()
                .filter(t -> t.order() >= from && t.order() <= to)
                .toList();

        System.out.println("[cleanup] Restricted to orders " + from + "-" + to + ": "
                + scoped.size() + " of " + tasks.size() + " task(s) will run.");
        return scoped;
    }

    private static CleanupTask toTask(JsonNode entity) {
        String name = text(entity, "name");
        int order = entity.path("order").asInt(Integer.MAX_VALUE);

        if (!entity.hasNonNull("order")) {
            throw new IllegalStateException(
                    "Cleanup entity '" + name + "' is missing 'order'. Order is what keeps deletes "
                            + "foreign-key safe, so it cannot be defaulted.");
        }

        MatchBy matchBy = MatchBy.parse(entity.path("matchBy").asText(null));
        String matchKey = entity.path("matchKey").asText(null);

        // Custom SQL wins when present; otherwise build the standard table/column delete.
        if (entity.hasNonNull("sql")) {
            return DbCleanupTask.withSql(name, order, entity.get("sql").asText(), matchBy, matchKey);
        }
        return DbCleanupTask.forTable(name, text(entity, "table"), text(entity, "column"),
                order, matchBy, matchKey);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.asText().isBlank()) {
            throw new IllegalStateException(
                    "Cleanup entity is missing required field '" + field + "' in " + PLAN_FILE + ": " + node);
        }
        return value.asText();
    }
}
