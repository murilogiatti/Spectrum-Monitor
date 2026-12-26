# Migration 3→4 candidate (private review)

Applies to ee9ad67ac49d0cb5fcb02d72c30dedb887e368ae.
This change replaces destructive fallback with an explicit migration. Versions 1 and 2 are intentionally not guessed: Room fails closed when a migration path is missing, rather than deleting data. Inspect those schemas and offer a verified backup/export and migration before permitting any update from them. No actual device data was changed.

SQLite in-memory verification passed using synthetic v3 sessions and snapshots. This does **not** establish that Room schema validation passes unless the Robolectric migration test below passes. Before installing or distributing, build and run an Android instrumentation migration test with real v3 DB, launch v4, check all existing tables/sessions and fresh v4 install, then check reopening an existing v4 database. Export/backup existing data before testing. Do not add entity @ColumnInfo defaults or change schema version without assessing v4 compatibility. The CI now includes a Robolectric test of the generated Room database, initialized with synthetic v3 schema and rows, including reopening v4. Run `./gradlew :app:testDebugUnitTest :app:assembleDebug` in a prepared Android SDK environment, and test the installed v3→v4 upgrade separately. No Android SDK or Gradle caches were available here.

Other issues not in this candidate: CI only assembles debug APK; actual radio/foreground sampling, history navigation, permissions and backup/privacy behavior require device validation. No production APK/release is proposed.
