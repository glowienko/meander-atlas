package com.meanderatlas.atlas.adapter.persistence;

final class ListKindRankSql {

    private ListKindRankSql() {}

    static String rankOf(String column) {
        return """
        CASE %s
            WHEN 'STARRED' THEN 5
            WHEN 'FAVORITE' THEN 4
            WHEN 'WANT_TO_GO' THEN 3
            WHEN 'CUSTOM' THEN 2
            ELSE 1
        END
        """
                .formatted(column);
    }
}
