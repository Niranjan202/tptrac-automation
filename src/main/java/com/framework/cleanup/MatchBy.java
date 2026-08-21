package com.framework.cleanup;

import com.framework.utils.ConfigReader;
import com.framework.utils.PropertyDataReader;
import com.framework.utils.TestDataFactory;

import java.util.Locale;

/**
 * How a cleanup task recognises a row as automation-created.
 *
 * Every strategy produces a value that is bound as a parameter — never concatenated —
 * so the match value cannot alter the shape of the statement.
 */
public enum MatchBy {

    /**
     * Matches a name/code column against the automation prefix, e.g. {@code AUTO_%}.
     * Use for records automation names itself, such as {@code vendor.MemberMaster.Name}.
     */
    NAME_PREFIX {
        @Override
        public String pattern(String matchKey) {
            return escapeLike(TestDataFactory.prefix()) + "%";
        }
    },

    /**
     * Matches the {@code CreatedBy} audit column against the automation application user.
     *
     * Necessary for tables with no name column — {@code vendor.AssessmentCalendarMaster}
     * is the case that forced this: an assessment carries no name automation could prefix,
     * so the only marker of "automation made this" is who was logged in at the time.
     *
     * TPTrac writes CreatedBy as {@code <login>-<Action>} (e.g. {@code a@b.com-AddMemberMaster}),
     * so the pattern anchors on the login and wildcards the action suffix.
     */
    CREATED_BY {
        @Override
        public String pattern(String matchKey) {
            return escapeLike(ConfigReader.getAutomationAppUser()) + "%";
        }
    },

    /**
     * Matches one exact value read from a test-data properties file.
     *
     * This exists because some test data is a fixed, business-meaningful identifier that
     * cannot carry an {@code AUTO_} prefix — the Users module creates a specific account,
     * {@code testuser2@secureyesdev.com}. Keying cleanup off the same properties entry the
     * test reads means the two can never drift: change the id in one place and cleanup
     * follows.
     *
     * {@code matchKey} is {@code <classpath-file>#<property-key>}, e.g.
     * {@code test-data/users.properties#auditor.newUser.userId}.
     * The value is bound verbatim — no wildcard — so it deletes that row and nothing else.
     */
    CONFIG_VALUE {
        @Override
        public String pattern(String matchKey) {
            if (matchKey == null || !matchKey.contains("#")) {
                throw new IllegalStateException(
                        "matchBy 'configValue' requires a matchKey of the form "
                                + "'<classpath-file>#<property-key>', e.g. "
                                + "'test-data/users.properties#auditor.newUser.userId'. Got: " + matchKey);
            }
            String[] parts = matchKey.split("#", 2);
            return PropertyDataReader.of(parts[0]).get(parts[1]);
        }
    };

    /**
     * The value to bind. Resolved at execution time so a config or data change takes effect
     * without a rebuild.
     *
     * @param matchKey only used by {@link #CONFIG_VALUE}; ignored by the others
     */
    public abstract String pattern(String matchKey);

    /** True when this strategy binds an exact value rather than a LIKE pattern. */
    public boolean isExactMatch() {
        return this == CONFIG_VALUE;
    }

    /**
     * Escapes the LIKE metacharacters {@code _}, {@code %} and {@code [} with a backslash.
     *
     * This matters more than it looks. The default prefix {@code AUTO_} contains an
     * underscore, which LIKE reads as "any single character" — unescaped, {@code AUTO_%}
     * would also match {@code AUTOX_Something}. The same applies to the TPTrac logins,
     * which look like {@code mo_bank_6@...}. Statements built with these patterns must
     * pair them with {@code ESCAPE '\'}.
     */
    static String escapeLike(String value) {
        return value.replace("\\", "\\\\")
                .replace("_", "\\_")
                .replace("%", "\\%")
                .replace("[", "\\[");
    }

    public static MatchBy parse(String value) {
        if (value == null || value.isBlank()) {
            return NAME_PREFIX;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "nameprefix", "name_prefix", "prefix" -> NAME_PREFIX;
            case "createdby", "created_by" -> CREATED_BY;
            case "configvalue", "config_value", "config" -> CONFIG_VALUE;
            default -> throw new IllegalArgumentException(
                    "Unknown matchBy '" + value + "'. Expected 'namePrefix', 'createdBy' or 'configValue'.");
        };
    }
}
