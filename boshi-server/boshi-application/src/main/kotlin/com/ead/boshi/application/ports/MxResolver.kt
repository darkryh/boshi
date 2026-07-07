package com.ead.boshi.application.ports

import com.ead.boshi.domain.MxRecord

interface MxResolver {
    suspend fun resolve(domain: String): List<MxRecord>
}
