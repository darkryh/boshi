package com.ead.boshi.storage.tables

object DatabaseSchemas {
    const val Mail = "service_mail"

    fun mailTable(name: String): String = "$Mail.$name"
}
