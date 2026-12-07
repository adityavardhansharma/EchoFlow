package com.echoflow.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatThread::class, ChatMessage::class, CustomModel::class, LocalModel::class,
        DeepResearchModel::class, ResearchRun::class, AdvisorProfile::class, FusionPanel::class,
        AgentProfile::class, BrowserSession::class, BrowserStep::class,
        Artifact::class, ArtifactVersion::class,
        ImageModel::class, GeneratedImage::class,
        VideoModel::class, GeneratedVideo::class,
        Project::class, ProjectDocument::class, com.echoflow.data.memory.MemorySync::class,
        ScheduleTask::class, ScheduleRun::class, com.echoflow.data.usage.UsageRecord::class,
        com.echoflow.weave.runtime.storage.WeaveBlockRow::class,
        com.echoflow.weave.runtime.storage.WeaveVersionRow::class,
        com.echoflow.weave.runtime.storage.WeaveLibraryRow::class,
        AppFlag::class,
    ],
    version = 34, // v34: durable app flags (Intelligent UI intro seen once)
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun memorySyncDao(): com.echoflow.data.memory.MemorySyncDao
    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): MessageDao
    abstract fun customModelDao(): CustomModelDao
    abstract fun localModelDao(): LocalModelDao
    abstract fun deepResearchModelDao(): DeepResearchModelDao
    abstract fun researchRunDao(): ResearchRunDao
    abstract fun advisorProfileDao(): AdvisorProfileDao
    abstract fun fusionPanelDao(): FusionPanelDao
    abstract fun agentProfileDao(): AgentProfileDao
    abstract fun browserSessionDao(): BrowserSessionDao
    abstract fun browserStepDao(): BrowserStepDao
    abstract fun artifactDao(): ArtifactDao
    abstract fun artifactVersionDao(): ArtifactVersionDao
    abstract fun imageModelDao(): ImageModelDao
    abstract fun generatedImageDao(): GeneratedImageDao
    abstract fun videoModelDao(): VideoModelDao
    abstract fun generatedVideoDao(): GeneratedVideoDao
    abstract fun projectDao(): ProjectDao
    abstract fun projectDocumentDao(): ProjectDocumentDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun usageDao(): com.echoflow.data.usage.UsageDao
    abstract fun weaveBlockDao(): com.echoflow.weave.runtime.storage.WeaveBlockDao
    abstract fun weaveVersionDao(): com.echoflow.weave.runtime.storage.WeaveVersionDao
    abstract fun weaveLibraryDao(): com.echoflow.weave.runtime.storage.WeaveLibraryDao
    abstract fun weaveStorageDao(): com.echoflow.weave.runtime.storage.WeaveStorageDao
    abstract fun appFlagDao(): AppFlagDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Version 2 added the nullable reasoning trace to chat messages. The original app used
         * destructive fallback for this upgrade; keeping the explicit migration here ensures
         * users of the first release retain their conversations.
         */
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN reasoning TEXT")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN toolEventsJson TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN citationsJson TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS local_models (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "fileName TEXT NOT NULL, " +
                        "sizeBytes INTEGER NOT NULL, " +
                        "source TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN segmentsJson TEXT")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS deep_research_models (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS research_runs (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "chatId TEXT NOT NULL, " +
                        "topic TEXT NOT NULL, " +
                        "engineId TEXT NOT NULL, " +
                        "engineKind TEXT NOT NULL, " +
                        "engineLabel TEXT NOT NULL, " +
                        "searchProvider TEXT, " +
                        "maxSearches INTEGER NOT NULL, " +
                        "maxSources INTEGER NOT NULL, " +
                        "providerJobId TEXT, " +
                        "status TEXT NOT NULL, " +
                        "phase TEXT, " +
                        "progressDone INTEGER NOT NULL, " +
                        "progressTotal INTEGER NOT NULL, " +
                        "planJson TEXT, " +
                        "sourcesJson TEXT, " +
                        "report TEXT, " +
                        "error TEXT, " +
                        "assistantMessageId TEXT, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_research_runs_chatId ON research_runs (chatId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_research_runs_status ON research_runs (status)")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_runs ADD COLUMN level TEXT")
                db.execSQL("ALTER TABLE research_runs ADD COLUMN costInfo TEXT")
                db.execSQL("ALTER TABLE research_runs ADD COLUMN maxCredits INTEGER NOT NULL DEFAULT 2500")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_models ADD COLUMN maxTokens INTEGER")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS advisor_profiles (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "modelId TEXT NOT NULL, " +
                        "modelName TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS fusion_panels (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "modelIds TEXT NOT NULL, " +
                        "modelNames TEXT NOT NULL, " +
                        "judgeModelId TEXT, " +
                        "createdAt INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_runs ADD COLUMN localAttachmentUri TEXT")
                db.execSQL("ALTER TABLE research_runs ADD COLUMN localAttachmentMimeType TEXT")
                db.execSQL("ALTER TABLE research_runs ADD COLUMN localAttachmentName TEXT")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS agent_profiles (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "workerModelId TEXT NOT NULL, " +
                        "workerModelName TEXT NOT NULL, " +
                        "maxToolCalls INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS browser_sessions (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "chatId TEXT NOT NULL, " +
                        "goal TEXT NOT NULL, " +
                        "resolvedUrl TEXT, " +
                        "scrapeId TEXT, " +
                        "liveViewUrl TEXT, " +
                        "interactiveLiveViewUrl TEXT, " +
                        "status TEXT NOT NULL, " +
                        "phase TEXT, " +
                        "pendingKind TEXT, " +
                        "pendingInstruction TEXT, " +
                        "pendingDraft TEXT, " +
                        "candidatesJson TEXT, " +
                        "lastOutput TEXT, " +
                        "error TEXT, " +
                        "openedAt INTEGER, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "lastActivityAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(chatId) REFERENCES chat_threads(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_browser_sessions_chatId ON browser_sessions (chatId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_browser_sessions_status ON browser_sessions (status)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS browser_steps (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "sessionId TEXT NOT NULL, " +
                        "role TEXT NOT NULL, " +
                        "text TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(sessionId) REFERENCES browser_sessions(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_browser_steps_sessionId ON browser_steps (sessionId)")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS artifacts (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "chatId TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "currentVersion INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(chatId) REFERENCES chat_threads(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artifacts_chatId ON artifacts (chatId)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS artifact_versions (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "artifactId TEXT NOT NULL, " +
                        "versionNumber INTEGER NOT NULL, " +
                        "content TEXT NOT NULL, " +
                        "sourcePrompt TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(artifactId) REFERENCES artifacts(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artifact_versions_artifactId ON artifact_versions (artifactId)")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS image_models (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS generated_images (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "chatId TEXT NOT NULL, " +
                        "filePath TEXT NOT NULL, " +
                        "prompt TEXT NOT NULL, " +
                        "parentId TEXT, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(chatId) REFERENCES chat_threads(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generated_images_chatId ON generated_images (chatId)")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS local_image_models (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "directoryName TEXT NOT NULL, " +
                        "installedBytes INTEGER NOT NULL, " +
                        "sourceRevision TEXT NOT NULL, " +
                        "sourceCheckpointSha256 TEXT NOT NULL, " +
                        "bundleSha256 TEXT NOT NULL, " +
                        "licenseId TEXT NOT NULL, " +
                        "activationPhrase TEXT, " +
                        "defaultNegativePrompt TEXT, " +
                        "bundleFormatVersion INTEGER NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
            }
        }

        /** Existing v14 installs were all MediaPipe directory bundles. */
        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE local_image_models ADD COLUMN runtime TEXT NOT NULL " +
                        "DEFAULT 'mediapipe'"
                )
                db.execSQL(
                    "ALTER TABLE local_image_models ADD COLUMN modelFileName TEXT"
                )
            }
        }

        /**
         * Video generation. `generated_videos` doubles as the async job store, so it carries
         * the provider job id and polling URL alongside the downloaded file path — a run
         * interrupted by a kill is resumable from these rows alone.
         */
        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS video_models (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "addedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS generated_videos (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "chatId TEXT NOT NULL, " +
                        "prompt TEXT NOT NULL, " +
                        "modelId TEXT NOT NULL, " +
                        "jobId TEXT, " +
                        "pollingUrl TEXT, " +
                        "status TEXT NOT NULL, " +
                        "filePath TEXT, " +
                        "aspectRatio TEXT, " +
                        "resolution TEXT, " +
                        "error TEXT, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(chatId) REFERENCES chat_threads(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generated_videos_chatId ON generated_videos (chatId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generated_videos_status ON generated_videos (status)")
            }
        }

        /**
         * On-device image generation is gone: the two diffusion runtimes were ~81 MB of the
         * APK and the models they could actually run were not worth it. Only the install
         * bookkeeping lives in Room — the bundles themselves are files under
         * filesDir/image_models/, swept separately on first launch after the upgrade.
         */
        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS local_image_models")
            }
        }

        /**
         * Chat and Imagine become separate surfaces, each with its own history. The default
         * on this column IS the grandfather rule: every conversation that already exists —
         * including ones full of generated images — becomes a Chat thread, with no content
         * inspection and nothing rewritten. New threads are stamped from the active mode.
         */
        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN kind TEXT NOT NULL DEFAULT 'chat'")
            }
        }

        /** Prompt-edit reply history: older assistant answers live as JSON on the latest row. */
        internal val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN replyVersionsJson TEXT")
            }
        }

        internal val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN pinnedAt INTEGER")
            }
        }

        /**
         * The Deep Research step timeline. Both columns are purely additive — no table rebuild,
         * no data movement — so every existing run and every finished report stored on
         * `chat_messages.segmentsJson` is left exactly as it was.
         *
         * `uiVersion` defaults to 1, which is what quarantines the old data: existing rows are
         * stamped legacy for free and keep rendering through `ui/legacy`, while new runs are
         * inserted at 2 and get the timeline. Finished reports are dispatched separately, on the
         * persisted segment type ("report"/"data" = legacy, "research" = new), so old chats can
         * never be reclassified by a default.
         */
        internal val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_runs ADD COLUMN stepsJson TEXT")
                db.execSQL("ALTER TABLE research_runs ADD COLUMN uiVersion INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * Projects. Two new tables plus an additive nullable column on chat_threads — no data
         * movement, so every existing conversation is untouched and simply starts life with a
         * null projectId (a loose chat). The projectId column is deliberately *not* a foreign
         * key: a project delete returns its chats to the drawer rather than cascading them away,
         * which the app does in code. The index matches ChatThread's declared Index("projectId").
         */
        internal val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // No DEFAULT clauses: the entity fields carry no @ColumnInfo(defaultValue), so a
                // fresh Room install creates these columns without SQL defaults — the migrated
                // table must match that exactly. Every insert supplies all columns anyway.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS projects (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "instructions TEXT NOT NULL, " +
                        "colorIndex INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS project_documents (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "projectId TEXT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "mimeType TEXT NOT NULL, " +
                        "sizeBytes INTEGER NOT NULL, " +
                        "filePath TEXT NOT NULL, " +
                        "extractedText TEXT, " +
                        "addedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_project_documents_projectId ON project_documents (projectId)")
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN projectId TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_chat_threads_projectId ON chat_threads (projectId)")
            }
        }

        /**
         * Project-file extraction status. Additive, nullable — no DEFAULT (matches the
         * no-defaultValue entity policy). Existing rows keep extractionStatus = NULL
         * and are read as UNKNOWN, then backfilled the next time that project is opened.
         */
        internal val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE project_documents ADD COLUMN extractionStatus TEXT")
                db.execSQL("ALTER TABLE project_documents ADD COLUMN extractionTier TEXT")
            }
        }

        /**
         * Multi-file chat attachments. One additive, nullable column — no DEFAULT (matches the
         * no-defaultValue entity policy). Existing rows keep attachmentsJson = NULL and are read
         * through the legacy single `localAttachment*` columns by [ChatMessage.attachments], so
         * every existing message renders exactly as before.
         */
        internal val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN attachmentsJson TEXT")
            }
        }

        /**
         * Gallery hide flag. Additive, nullable — no DEFAULT (matches the no-defaultValue entity
         * policy). Existing rows stay listed (NULL reads as visible).
         */
        internal val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE artifacts ADD COLUMN hiddenFromGallery INTEGER")
            }
        }

        internal val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS memory_sync (chatId TEXT NOT NULL, generation INTEGER NOT NULL, revision TEXT NOT NULL, sentRevision TEXT NOT NULL, documentId TEXT NOT NULL, status TEXT NOT NULL, updatedAt INTEGER NOT NULL, includesLocal INTEGER NOT NULL, PRIMARY KEY(chatId, generation))")
            }
        }

        /**
         * Jev Router decision record. Additive, nullable — no DEFAULT (matches the
         * no-defaultValue entity policy). Existing rows keep jevJson = NULL and the
         * Echo Labs > Jev history simply skips them.
         */
        internal val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN jevJson TEXT")
            }
        }

        internal val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS schedules (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, instruction TEXT NOT NULL, modelId TEXT NOT NULL, status TEXT NOT NULL, unit TEXT NOT NULL, interval INTEGER NOT NULL, anchorAt INTEGER NOT NULL, zoneId TEXT NOT NULL, nextRunAt INTEGER, revision INTEGER NOT NULL, needsWeb INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_schedules_status ON schedules(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_schedules_nextRunAt ON schedules(nextRunAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS schedule_runs (id TEXT NOT NULL PRIMARY KEY, taskId TEXT NOT NULL, scheduledAt INTEGER NOT NULL, status TEXT NOT NULL, startedAt INTEGER, finishedAt INTEGER, resultChatId TEXT, error TEXT, FOREIGN KEY(taskId) REFERENCES schedules(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_schedule_runs_taskId ON schedule_runs(taskId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_schedule_runs_status ON schedule_runs(status)")
            }
        }

        /**
         * Schedules become conversations. Every column is additive; `weekdays` defaults to 0,
         * which [ScheduleTime] reads as "the anchor's weekday", so v28 weekly schedules keep
         * running unchanged. Chats written by v28 runs are tagged with their schedule so the
         * drawer can mark them — the only backfill, and it copies an existing link.
         */
        internal val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE schedules ADD COLUMN weekdays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE schedules ADD COLUMN endAt INTEGER")
                db.execSQL("ALTER TABLE schedules ADD COLUMN threadId TEXT")
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN scheduleId TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN scheduleEvent TEXT")
                db.execSQL(
                    "UPDATE chat_threads SET scheduleId = (SELECT taskId FROM schedule_runs " +
                        "WHERE schedule_runs.resultChatId = chat_threads.id LIMIT 1) " +
                        "WHERE id IN (SELECT resultChatId FROM schedule_runs WHERE resultChatId IS NOT NULL)"
                )
            }
        }

        /** The spend ledger: one row per provider request, as the provider reported it. */
        internal val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS usage_records (id TEXT NOT NULL, provider TEXT NOT NULL, keyHash TEXT NOT NULL, createdAt INTEGER NOT NULL, kind TEXT NOT NULL, model TEXT, externalId TEXT, inputTokens INTEGER, outputTokens INTEGER, cachedTokens INTEGER, reasoningTokens INTEGER, costUsd REAL, credits REAL, audioSeconds REAL, detail TEXT, PRIMARY KEY(id))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_usage_records_provider_keyHash_createdAt ON usage_records(provider, keyHash, createdAt)")
            }
        }

        /** Each chat remembers its own model. Additive; older chats stay NULL and keep the current pick. */
        internal val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN modelId TEXT")
            }
        }

        internal val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN quotesJson TEXT")
            }
        }

        /**
         * v33: Echo UI (05 §9.2). Weave blocks keep their own state and versions next to the
         * message they came from (cascading with it), the Library holds kept blocks, and each chat
         * can override the global Intelligent UI level (`NULL` = follow the setting).
         */
        internal val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weave_blocks` (`id` TEXT NOT NULL, `chatId` TEXT NOT NULL, " +
                        "`messageId` TEXT NOT NULL, `blockKey` INTEGER NOT NULL, `blockId` TEXT NOT NULL, " +
                        "`version` INTEGER NOT NULL, `form` TEXT NOT NULL, `source` TEXT NOT NULL, " +
                        "`stateJson` TEXT NOT NULL, `historyJson` TEXT NOT NULL, `lazyJson` TEXT NOT NULL, " +
                        "`queryJson` TEXT NOT NULL, `consentJson` TEXT NOT NULL, `firedJson` TEXT NOT NULL, " +
                        "`askLogJson` TEXT NOT NULL, `uiStateJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`messageId`) " +
                        "REFERENCES `chat_messages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_weave_blocks_messageId_blockKey` ON `weave_blocks` (`messageId`, `blockKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weave_blocks_chatId` ON `weave_blocks` (`chatId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weave_blocks_blockId` ON `weave_blocks` (`blockId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weave_versions` (`rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`blockRowId` TEXT NOT NULL, `version` INTEGER NOT NULL, `source` TEXT NOT NULL, " +
                        "`cause` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`blockRowId`) " +
                        "REFERENCES `weave_blocks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_weave_versions_blockRowId_version` ON `weave_versions` (`blockRowId`, `version`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weave_library` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`icon` TEXT NOT NULL, `source` TEXT NOT NULL, `stateJson` TEXT NOT NULL, " +
                        "`lazyJson` TEXT NOT NULL, `pinnedWidgetId` INTEGER, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("ALTER TABLE chat_threads ADD COLUMN intelligentUi TEXT")
            }
        }

        /** One row per durable mark, so a dismissed intro stays dismissed across updates. */
        internal val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `app_flags` (`key` TEXT NOT NULL, `value` INTEGER NOT NULL, PRIMARY KEY(`key`))")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "local_chat_database"
                )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21,
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                    MIGRATION_25_26,
                    MIGRATION_26_27,
                    MIGRATION_27_28,
                    MIGRATION_28_29,
                    MIGRATION_29_30,
                    MIGRATION_30_31,
                    MIGRATION_31_32,
                    MIGRATION_32_33,
                    MIGRATION_33_34,
                )
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
