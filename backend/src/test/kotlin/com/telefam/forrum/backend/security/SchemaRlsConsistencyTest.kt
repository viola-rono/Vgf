package com.telefam.forrum.backend.security

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class SchemaRlsConsistencyTest {

    private fun resolveBackendRoot(): File {
        val cwd = File(".").absoluteFile
        return if (File(cwd, "migrations").isDirectory) cwd else File(cwd, "backend")
    }

    @Test
    fun `repair privacy and stories migrations allow every rate limit scope used by backend routes`() {
        val root = resolveBackendRoot()
        val migration = File(root, "migrations/014_stories_and_media_pipeline.sql").readText()
        val srcRoot = File(root, "src/main/kotlin")

        val scopeRegex = Regex(""""([A-Z0-9_]+_(?:USER|IP|DEVICE))"""")
        val ignoredLiterals = setOf("DATABASE_USER", "INVALID_DEVICE", "INVALID_USER")

        val usedScopes = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                scopeRegex.findAll(file.readText()).map { it.groupValues[1] }
            }
            .filterNot { it in ignoredLiterals }
            .toSortedSet()

        assertTrue(usedScopes.contains("CHAT_ENVELOPE_USER"))
        assertTrue(usedScopes.contains("PUSH_TOKEN_USER"))
        assertTrue(usedScopes.contains("PUSH_PREFS_USER"))
        assertTrue(usedScopes.contains("CHAT_PRIVACY_USER"))
        assertTrue(usedScopes.contains("CHAT_REQUESTS_USER"))
        assertTrue(usedScopes.contains("STORIES_FEED_USER"))
        assertTrue(usedScopes.contains("STORIES_CREATE_USER"))
        assertTrue(usedScopes.contains("STORIES_UPLOAD_USER"))
        assertTrue(usedScopes.contains("STORIES_ENGAGE_USER"))
        assertTrue(usedScopes.contains("STORIES_MUSIC_USER"))
        assertTrue(usedScopes.contains("STORIES_METRICS_USER"))

        val missing = usedScopes.filterNot { migration.contains("'$it'") }
        assertTrue(missing.isEmpty(), "Missing rate-limit scopes in 014 migration: $missing")
    }

    @Test
    fun `migrations enable force rls and grants for all social chat push media privacy and story tables`() {
        val root = resolveBackendRoot()
        val migration = File(root, "migrations/012_schema_rls_grants_and_media_repair.sql").readText() + "\n" +
            File(root, "migrations/013_chat_privacy_and_message_requests.sql").readText() + "\n" +
            File(root, "migrations/014_stories_and_media_pipeline.sql").readText() + "\n" +
            File(root, "migrations/015_story_moderation_appeals.sql").readText()

        val requiredTables = listOf(
            "user_nicknames",
            "user_reports",
            "user_devices",
            "user_one_time_prekeys",
            "chat_conversations",
            "chat_messages",
            "chat_user_settings",
            "chat_pin_backups",
            "chat_device_link_sessions",
            "user_push_tokens",
            "user_notification_preferences",
            "media_blobs",
            "user_chat_privacy",
            "stories",
            "story_items",
            "story_custom_audience",
            "story_views",
            "story_likes",
            "story_mutes",
            "story_reports",
            "story_processing_jobs",
            "story_media_fingerprints",
            "story_moderation_events",
            "story_moderation_appeals"
        )

        for (table in requiredTables) {
            assertTrue(
                migration.contains("ALTER TABLE $table ENABLE ROW LEVEL SECURITY;"),
                "Missing ENABLE RLS for $table"
            )
            assertTrue(
                migration.contains("ALTER TABLE $table FORCE ROW LEVEL SECURITY;"),
                "Missing FORCE RLS for $table"
            )
            assertTrue(
                Regex("""GRANT\s+[^;]*\b$table\b[^;]*TO\s+telefam_app;""", setOf(RegexOption.DOT_MATCHES_ALL))
                    .containsMatchIn(migration),
                "Missing GRANT to telefam_app for $table"
            )
        }
        assertTrue(migration.contains("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO telefam_app;"))
    }

    @Test
    fun `no backend query joins user_nicknames on nonexistent owner_id column`() {
        val root = resolveBackendRoot()
        val srcRoot = File(root, "src/main/kotlin")

        val offenders = srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("un.owner_id") }
            .map { it.name }
            .toList()

        assertFalse(offenders.isNotEmpty(), "Found nonexistent un.owner_id in: $offenders")
    }
}
