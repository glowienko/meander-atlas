package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.lists.ListPreference;
import com.meanderatlas.atlas.domain.lists.ListPreferenceRepository;
import com.meanderatlas.shared.UserId;
import java.sql.Types;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcListPreferenceRepository implements ListPreferenceRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcListPreferenceRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void upsert(UserId userId, ListPreference preference) {
        jdbcTemplate.update(
                """
                INSERT INTO list_preferences (
                    user_id, list_name, color_hex, hidden, updated_at
                )
                VALUES (
                    CAST(:userId AS uuid),
                    :listName,
                    CAST(:colorHex AS TEXT),
                    :hidden,
                    now()
                )
                ON CONFLICT (user_id, list_name) DO UPDATE
                SET color_hex = EXCLUDED.color_hex,
                    hidden = EXCLUDED.hidden,
                    updated_at = now()
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("listName", preference.listName())
                        .addValue("colorHex", preference.colorHex(), Types.VARCHAR)
                        .addValue("hidden", preference.hidden()));
    }

    @Override
    public void ensureDefault(UserId userId, String listName) {
        jdbcTemplate.update(
                """
                INSERT INTO list_preferences (user_id, list_name, color_hex, hidden, updated_at)
                VALUES (CAST(:userId AS uuid), :listName, NULL, FALSE, now())
                ON CONFLICT (user_id, list_name) DO NOTHING
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("listName", listName));
    }

    @Override
    public void deleteByListName(UserId userId, String listName) {
        jdbcTemplate.update(
                """
                DELETE FROM list_preferences
                WHERE user_id = CAST(:userId AS uuid)
                  AND list_name = :listName
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("listName", listName));
    }
}
