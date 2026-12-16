package com.ead.playground

import io.github.darkryh.katalyst.migrations.sql.SqlMigration

class DemoSchema : SqlMigration() {
    override val id = "1_demo_queue"
    override val description = "Daily sending budgets and isolated playground queue"

    override fun statements() = listOf(
        """CREATE TABLE demo_jobs (
            id uuid PRIMARY KEY, request_key text UNIQUE NOT NULL, target text NOT NULL,
            source_hash text NOT NULL, recipient text, remaining integer NOT NULL, reset_at bigint NOT NULL,
            created timestamptz NOT NULL DEFAULT now(), due timestamptz DEFAULT now(),
            attempts integer NOT NULL DEFAULT 0, state text NOT NULL DEFAULT 'queued')""",
        "CREATE TABLE demo_suppression (target text PRIMARY KEY)"
    )
}
