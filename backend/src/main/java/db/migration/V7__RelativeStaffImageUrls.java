package db.migration;

import com.datingapp.backend.media.MediaUrls;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * V7 (Phase 7): staff photo URLs were stored absolute ({@code http(s)://<host>/uploads/<uuid>.jpg}, built from
 * whatever request created them); every other image URL is relative. This makes them relative too, so
 * MediaController serves them under the same rules (root issues A4, S6).
 *
 * Safety, as the owner asked:
 * <ul>
 *   <li>Only URLs that name a stored upload are rewritten: {@code /uploads/} followed by a lower-case UUID and
 *       {@code .jpg} or {@code .png} (MediaUrls), behind an http(s) host. The host itself is not checked: it was
 *       taken from the request at the time and cannot be known now.</li>
 *   <li>Anything else (another site, another path, a hand-typed value) is left exactly as it is and its id is
 *       logged. The application never shows such a URL (the staff mappers return null for it), so it is harmless but kept for review.</li>
 *   <li>Counts are checked before and after, per table: non-null URLs must be unchanged, every rewritten row
 *       must now hold its relative form, and the unrecognised rows must be untouched. Any mismatch stops the
 *       migration with an error.</li>
 * </ul>
 */
public class V7__RelativeStaffImageUrls extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V7__RelativeStaffImageUrls.class);

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        for(String table : List.of("moderators", "managers")){
            migrateTable(connection, table);
        }
    }

    private void migrateTable(Connection connection, String table) throws SQLException {
        Map<Long, String> before = urls(connection, table);

        Map<Long, String> rewrites = new LinkedHashMap<>();
        List<Long> alreadyRelative = new ArrayList<>();
        List<Long> unrecognised = new ArrayList<>();

        for(Map.Entry<Long, String> row : before.entrySet()){
            Optional<String> relative = MediaUrls.toRelative(row.getValue());
            if(relative.isEmpty()){
                unrecognised.add(row.getKey());
            } else if(relative.get().equals(row.getValue())){
                alreadyRelative.add(row.getKey());
            } else {
                rewrites.put(row.getKey(), relative.get());
            }
        }

        try(PreparedStatement update = connection.prepareStatement("UPDATE " + table + " SET image_url = ? WHERE id = ? AND image_url = ?")){
            for(Map.Entry<Long, String> rewrite : rewrites.entrySet()){
                update.setString(1, rewrite.getValue());
                update.setLong(2, rewrite.getKey());
                update.setString(3, before.get(rewrite.getKey()));
                if(update.executeUpdate() != 1){
                    throw new IllegalStateException("V7: " + table + " row " + rewrite.getKey() + " changed during the migration");
                }
            }
        }

        // Verify.
        Map<Long, String> after = urls(connection, table);
        if(after.size() != before.size()){
            throw new IllegalStateException("V7: " + table + " had " + before.size() + " image URLs before and " + after.size() + " after");
        }
        for(Map.Entry<Long, String> rewrite : rewrites.entrySet()){
            if(!rewrite.getValue().equals(after.get(rewrite.getKey()))){
                throw new IllegalStateException("V7: " + table + " row " + rewrite.getKey() + " was not rewritten as expected");
            }
        }
        for(Long id : unrecognised){
            if(!before.get(id).equals(after.get(id))){
                throw new IllegalStateException("V7: " + table + " row " + id + " (unrecognised URL) must not change");
            }
        }

        log.info("V7 {}: {} image URLs; {} rewritten to relative, {} already relative, {} unrecognised and left unchanged{}",
            table, before.size(), rewrites.size(), alreadyRelative.size(), unrecognised.size(),
            unrecognised.isEmpty() ? "" : " (ids " + unrecognised + "; they are not shown by the application)");
    }

    private static Map<Long, String> urls(Connection connection, String table) throws SQLException {
        Map<Long, String> urls = new LinkedHashMap<>();
        try(Statement statement = connection.createStatement();
            ResultSet rows = statement.executeQuery("SELECT id, image_url FROM " + table + " WHERE image_url IS NOT NULL ORDER BY id")){
            while(rows.next()){
                urls.put(rows.getLong(1), rows.getString(2));
            }
        }
        return urls;
    }
}
